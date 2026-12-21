"""One game run in a fresh, isolated game folder, so the real profile is only read, never changed.

usage: run_game.py <label> <budget in ms, or - to leave Swiftmatica out> [-Dswiftbench.option=value ...]
Settings, as environment variables or in build.local.json: MODS_DIR (a CurseForge profile's mods folder), TEST_WORLD (a saved
world), TEST_BUILD (a .litematic file). Per run: MOD_JAR, MOD_EXTRA ("name=value,..." for swiftmatica.properties), GAME_DIR.
"""
import json
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2]))
import build

PROFILE = build.MODS_DIR.parent
OUT = build.BUILD / "game-tests"
NATIVES = build.INSTALL / "natives" / f"fabric-{build.LOADER_VERSION}-{build.GAME_VERSION}"
TIMEOUT_SECONDS = 200
# Dynamic FPS throttles unfocused windows, which would fake the numbers.
LEFT_OUT = ("swiftmatica", "schematicfastload", "dynamic-fps")


def prepare(game: Path, budget: str) -> None:
    if game.exists():
        shutil.rmtree(game)
    for name in ("mods", "saves", "schematics"):
        (game / name).mkdir(parents=True)
    for jar in build.MODS_DIR.glob("*.jar"):
        if not jar.name.startswith(LEFT_OUT):
            shutil.copy2(jar, game / "mods")
    shutil.copy2(OUT / "swiftbench.jar", game / "mods")
    for name in ("config", "resourcepacks"):
        if (PROFILE / name).exists():
            shutil.copytree(PROFILE / name, game / name)
    shutil.copytree(build.setting("TEST_WORLD"), game / "saves/New World")
    shutil.copy2(build.setting("TEST_BUILD"), game / "schematics/Autostorage.litematic")
    options = (PROFILE / "options.txt").read_text(encoding="utf-8")
    for key, value in {"pauseOnLostFocus": "false", "inactivityFpsLimit": '"minimized"', "fullscreen": "false"}.items():
        options = re.sub(rf"(?m)^{key}:.*\n?", "", options) + f"{key}:{value}\n"
    (game / "options.txt").write_text(options, encoding="utf-8")
    settings = game / "config/litematica.json"
    data = json.loads(settings.read_text(encoding="utf-8"))
    data["Generic"]["renderThreadNoTimeout"] = True
    settings.write_text(json.dumps(data), encoding="utf-8")
    if budget != "-":
        default = next((build.BUILD / "libs").glob("swiftmatica-*.jar"), None)
        shutil.copy2(os.environ.get("MOD_JAR") or default, game / "mods")
        extra = os.environ.get("MOD_EXTRA", "").replace(",", "\n")
        (game / "config/swiftmatica.properties").write_text(f"renderBudgetMs={budget}\n{extra}\n", encoding="utf-8")


def classpath() -> str:
    """The class path of the profile's last start, from the launcher's own log."""
    lines = (PROFILE / "logs/instance_audit.txt").read_text(encoding="utf-8").splitlines()
    return re.search(r"-cp (\S+)", [line for line in lines if "Launch attempted" in line][-1]).group(1)


def command(game: Path, options: list[str]) -> list[str]:
    return [str(part) for part in (
        build.INSTALL / "java/java-runtime-epsilon/bin/java.exe", "-Xmx4096m", "-Xms256m", "-Xss1M",
        "--enable-native-access=ALL-UNNAMED", "--add-exports", "java.base/jdk.internal.misc=ALL-UNNAMED",
        f"-Djava.library.path={NATIVES}/java", f"-Djna.tmpdir={NATIVES}/jna",
        f"-Dorg.lwjgl.system.SharedLibraryExtractPath={NATIVES}/lwjgl", f"-Dio.netty.native.workdir={NATIVES}/netty",
        "-DFabricMcEmu= net.minecraft.client.main.Main ", *options, "-cp", classpath(),
        "net.fabricmc.loader.impl.launch.knot.KnotClient", "--username", "ModTest", "--version", "bench", "--gameDir", game,
        "--assetsDir", build.INSTALL / "assets", "--assetIndex", "34", "--uuid", "0" * 31 + "1", "--accessToken", "0",
        "--versionType", "release", "--quickPlaySingleplayer", "New World")]


def main() -> None:
    label, budget, *options = sys.argv[1:]
    game = OUT / os.environ.get("GAME_DIR", "game")
    prepare(game, budget)
    log, text, start = game / "logs/latest.log", "", time.time()
    with open(game / "stdout.txt", "w", encoding="utf-8", errors="replace") as out:
        process = subprocess.Popen(command(game, options), cwd=game, stdout=out, stderr=subprocess.STDOUT)
        while time.time() - start < TIMEOUT_SECONDS and process.poll() is None:
            text = log.read_text(encoding="utf-8", errors="replace") if log.exists() else ""
            if "SWIFTBENCH DONE" in text or "could not load" in text:
                break
            time.sleep(1)
        finished = "SWIFTBENCH DONE" in text
        if process.poll() is None:
            process.kill()
            process.wait()
    shutil.copy2(log, OUT / f"log-{label}.txt")
    if (game / "pics").exists():
        shutil.copytree(game / "pics", OUT / f"pics-{label}", dirs_exist_ok=True)
    print(f"== {label}: budget={budget} finished={finished}")
    for line in text.splitlines():
        if "SWIFTBENCH" in line or "Swiftmatica" in line:
            print(line[:1500])
    sys.exit(0 if finished else 1)


if __name__ == "__main__":
    main()
