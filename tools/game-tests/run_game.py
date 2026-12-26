"""One game run in a fresh, isolated game folder, so the real profile is only read, never changed.

usage: run_game.py <label> <budget in ms, or - to leave Swiftmatica out> [-Dswiftbench.option=value ...]
Settings, as environment variables or in build.local.json: MODS_DIR (a CurseForge profile's mods folder), TEST_WORLD (a saved
world), TEST_BUILD (a .litematic file). Per run: MOD_JAR, MOD_EXTRA ("name=value,..." for swiftmatica.properties), GAME_DIR,
SHADER (a shader pack .zip, needs Iris), WINDOW (such as 1920x1080), LITEMATICA_SET (Litematica settings to change, such as
"Visuals.enableSchematicOverlay=false,Visuals.schematicOverlayEnableSides=false").
MAIN_MENU=1 stays in the main menu and waits for the background upgrade of TEST_BUILD, which must be from an older game version.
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
NATIVES = OUT / f"natives-{build.GAME_VERSION}"
TIMEOUT_SECONDS = 150
WINDOW = os.environ.get("WINDOW", "0x0").split("x")
MAIN_MENU = os.environ.get("MAIN_MENU") == "1"
MENU_SECONDS = int(os.environ.get("MENU_SECONDS", "60"))
FINISHED = "Upgraded Autostorage" if MAIN_MENU else "SWIFTBENCH DONE"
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
    for key, value in {"pauseOnLostFocus": "false", "inactivityFpsLimit": '"minimized"', "fullscreen": "false",
                       "overrideWidth": WINDOW[0], "overrideHeight": WINDOW[1]}.items():
        options = re.sub(rf"(?m)^{key}:.*\n?", "", options) + f"{key}:{value}\n"
    (game / "options.txt").write_text(options, encoding="utf-8")
    settings = game / "config/litematica.json"
    data = json.loads(settings.read_text(encoding="utf-8"))
    data["Generic"]["renderThreadNoTimeout"] = True
    for item in filter(None, os.environ.get("LITEMATICA_SET", "").split(",")):
        name, value = item.split("=")
        group, key = name.split(".")
        old = data[group][key]
        data[group][key] = old | {"enabled": json.loads(value)} if isinstance(old, dict) else json.loads(value)
    settings.write_text(json.dumps(data), encoding="utf-8")
    use_shader_pack(game, os.environ.get("SHADER", ""))
    if budget != "-":
        jars = [Path(os.environ["MOD_JAR"])] if os.environ.get("MOD_JAR") else list((build.BUILD / "libs").glob("swiftmatica-*.jar"))
        if len(jars) != 1:
            build.fail(f"expected one built jar, found {len(jars)}; run build.py first")
        shutil.copy2(jars[0], game / "mods")
        extra = os.environ.get("MOD_EXTRA", "").replace(",", "\n")
        (game / "config/swiftmatica.properties").write_text(f"renderBudgetMs={budget}\n{extra}\n", encoding="utf-8")


def use_shader_pack(game: Path, pack: str) -> None:
    """Needs Iris. An empty name turns shader packs off."""
    iris = game / "config/iris.properties"
    if pack:
        (game / "shaderpacks").mkdir()
        shutil.copy2(pack, game / "shaderpacks")
    elif not iris.exists():
        return
    iris.write_text(f"enableShaders={str(bool(pack)).lower()}\nshaderPack={Path(pack).name}\n", encoding="utf-8")


def classpath(game_json: dict) -> str:
    """The Fabric loader's libraries win over the game's own copies, as in the launcher."""
    loader = build.INSTALL / "versions" / build.LOADER_VERSION_ID / f"{build.LOADER_VERSION_ID}.json"
    jars = {jar.parent.parent: jar for jar in reversed(build.library_jars(loader))}
    for lib in game_json["libraries"]:
        rules = lib.get("rules", [])
        if rules and not any(r["action"] == "allow" and r.get("os", {}).get("name", "windows") == "windows" for r in rules):
            continue
        jar = build.INSTALL / "libraries" / lib["downloads"]["artifact"]["path"]
        # A library and its natives share a folder, so natives get a key of their own.
        jars.setdefault(jar if "natives" in jar.name else jar.parent.parent, jar)
    return os.pathsep.join(map(str, [*jars.values(), build.INSTALL / "versions" / build.GAME_VERSION / f"{build.GAME_VERSION}.jar"]))


def java() -> Path:
    bundled = build.INSTALL / "java/java-runtime-epsilon/bin/java.exe"
    return bundled if bundled.exists() else build.JAVA_HOME / "bin/java.exe"


def command(game: Path, options: list[str]) -> list[str]:
    game_json = json.loads((build.INSTALL / "versions" / build.GAME_VERSION / f"{build.GAME_VERSION}.json").read_text(encoding="utf-8"))
    for name in ("java", "jna", "lwjgl", "netty"):
        (NATIVES / name).mkdir(parents=True, exist_ok=True)
    return [str(part) for part in (
        java(), "-Xmx4096m", "-Xms256m", "-Xss1M",
        "--enable-native-access=ALL-UNNAMED", "--add-exports", "java.base/jdk.internal.misc=ALL-UNNAMED",
        f"-Djava.library.path={NATIVES}/java", f"-Djna.tmpdir={NATIVES}/jna",
        f"-Dorg.lwjgl.system.SharedLibraryExtractPath={NATIVES}/lwjgl", f"-Dio.netty.native.workdir={NATIVES}/netty",
        "-DFabricMcEmu= net.minecraft.client.main.Main ", *options, "-cp", classpath(game_json),
        "net.fabricmc.loader.impl.launch.knot.KnotClient", "--username", "ModTest", "--version", "bench", "--gameDir", game,
        "--assetsDir", build.INSTALL / "assets", "--assetIndex", game_json["assetIndex"]["id"], "--uuid", "0" * 31 + "1", "--accessToken", "0",
        "--versionType", "release", *(() if MAIN_MENU else ("--quickPlaySingleplayer", "New World")))]


def save_threads(pid: int, target: Path) -> None:
    """Shows where a game that never finished got stuck."""
    jcmd = Path(build.JAVA_HOME) / "bin/jcmd.exe"
    with open(target, "w", encoding="utf-8") as out:
        subprocess.run([str(jcmd), str(pid), "Thread.print"], stdout=out, stderr=subprocess.STDOUT, timeout=30, check=False)


def main() -> None:
    label, budget, *options = sys.argv[1:]
    game = OUT / os.environ.get("GAME_DIR", "game")
    prepare(game, budget)
    log, text, start = game / "logs/latest.log", "", time.time()
    with open(game / "stdout.txt", "w", encoding="utf-8", errors="replace") as out:
        process = subprocess.Popen(command(game, options), cwd=game, stdout=out, stderr=subprocess.STDOUT)
        while time.time() - start < (MENU_SECONDS if MAIN_MENU else TIMEOUT_SECONDS) and process.poll() is None:
            text = log.read_text(encoding="utf-8", errors="replace") if log.exists() else ""
            if FINISHED in text or "could not load" in text:
                break
            time.sleep(1)
        finished = FINISHED in text
        if process.poll() is None:
            try:
                if not finished:
                    save_threads(process.pid, OUT / f"threads-{label}.txt")
            finally:
                process.kill()
                process.wait()
        elif not finished:
            print(f"== {label}: the game ended by itself with exit code {process.returncode}")
            shutil.copy2(game / "stdout.txt", OUT / f"stdout-{label}.txt")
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
