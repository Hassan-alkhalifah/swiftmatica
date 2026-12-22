"""A long game on a server: one small game hosts the world on this PC only, a second one with all mods joins it and plays.

usage: run_server_test.py <label> <minutes> <budget in ms, or - to leave Swiftmatica out> [-Dswiftbench.option=value ...]
Uses the settings of run_game.py. The results go to build/game-tests/server-<label>: both logs, the pictures and memory.csv with one
line per minute (memory of the whole process and of the graphics card).
"""
import csv
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

os.environ.setdefault("MAIN_MENU", "1")
import run_game  # noqa: E402  (reads MAIN_MENU when it is loaded)
from run_game import build  # noqa: E402

PORT = 25599
HOST_OPTIONS = {"renderDistance": "12", "simulationDistance": "10", "maxFps": "10", "overrideWidth": "320", "overrideHeight": "240",
                "resourcePacks": "[]"}
SILENT = {"soundCategory_master": "0.0"}
SAMPLE_SECONDS = 60
START_SECONDS = 120
EXTRA_MINUTES = 20
# Minecraft 26.x sometimes dies with an access violation while it starts, also without mods. That says nothing about this test.
START_ATTEMPTS = 4
COUNTERS = r"""
$p = Get-Process -Id {pid} -ErrorAction Stop
$g = (Get-Counter '\GPU Process Memory(pid_{pid}_*)\Dedicated Usage' -ErrorAction SilentlyContinue).CounterSamples | Measure-Object CookedValue -Sum
"$([int]($p.PrivateMemorySize64/1MB)) $([int]($p.WorkingSet64/1MB)) $([int]($g.Sum/1MB)) $($p.Threads.Count) $($p.HandleCount)"
"""


def set_options(game: Path, values: dict[str, str]) -> None:
    options = game / "options.txt"
    text = options.read_text(encoding="utf-8")
    for key, value in values.items():
        text = re.sub(rf"(?m)^{key}:.*\n?", "", text) + f"{key}:{value}\n"
    options.write_text(text, encoding="utf-8")


def prepare_host(game: Path) -> None:
    if game.exists():
        shutil.rmtree(game)
    (game / "mods").mkdir(parents=True)
    shutil.copy2(run_game.OUT / "swifthost.jar", game / "mods")
    shutil.copytree(build.setting("TEST_WORLD"), game / "saves/New World")
    text = (run_game.PROFILE / "options.txt").read_text(encoding="utf-8")
    (game / "options.txt").write_text(text, encoding="utf-8")
    set_options(game, {"pauseOnLostFocus": "false", "inactivityFpsLimit": '"minimized"', "fullscreen": "false"} | HOST_OPTIONS | SILENT)


def start(game: Path, options: list[str], player: str, extra: tuple[str, ...], heap: str) -> subprocess.Popen[bytes]:
    names = {"ModTest": player, "-Xmx4096m": heap}
    command = [names.get(part, part) for part in run_game.command(game, options)]
    with open(game / "stdout.txt", "w", encoding="utf-8", errors="replace") as out:
        return subprocess.Popen([*command, *extra], cwd=game, stdout=out, stderr=subprocess.STDOUT)


def log_of(game: Path) -> str:
    log = game / "logs/latest.log"
    return log.read_text(encoding="utf-8", errors="replace") if log.exists() else ""


def wait_for(text: str, game: Path, process: subprocess.Popen[bytes]) -> bool:
    end = time.time() + START_SECONDS
    while time.time() < end and process.poll() is None:
        if text in log_of(game):
            return True
        time.sleep(0.5)
    return False


def start_until(text: str, game: Path, results: Path, *how: object) -> subprocess.Popen[bytes]:
    for attempt in range(1, START_ATTEMPTS + 1):
        shutil.rmtree(game / "logs", ignore_errors=True)
        process = start(game, *how)
        if wait_for(text, game, process):
            return process
        print(f"== {game.name}: start {attempt} failed, exit code {process.poll()}")
        stop(process)
        shutil.copy2(game / "stdout.txt", results / f"failed-start-{game.name}-{attempt}.txt")
    sys.exit(f"== {game.name} did not start")


def stop(process: subprocess.Popen[bytes] | None) -> None:
    if process and process.poll() is None:
        process.kill()
        process.wait()


def memory(pid: int) -> list[str]:
    result = subprocess.run(["pwsh", "-NoProfile", "-Command", COUNTERS.replace("{pid}", str(pid))], capture_output=True, text=True,
                            timeout=40, check=False)
    return result.stdout.split()


def play(host: subprocess.Popen[bytes], client: subprocess.Popen[bytes], game: Path, minutes: int, table: Path) -> bool:
    begin = time.time()
    next_sample = begin + SAMPLE_SECONDS / 2
    with open(table, "w", encoding="utf-8", newline="") as out:
        rows = csv.writer(out)
        rows.writerow(["minute", "private_mb", "working_set_mb", "graphics_mb", "threads", "handles"])
        while time.time() - begin < (minutes + EXTRA_MINUTES) * 60:
            if "SWIFTBENCH DONE" in log_of(game):
                return True
            for name, process in (("host", host), ("client", client)):
                if process.poll() is not None:
                    print(f"== the {name} ended by itself with exit code {process.returncode}")
                    return False
            if time.time() >= next_sample:
                next_sample += SAMPLE_SECONDS
                rows.writerow([round((time.time() - begin) / 60, 1), *memory(client.pid)])
                out.flush()
            time.sleep(1)
    run_game.save_threads(client.pid, table.parent / "threads.txt")
    print("== not finished in time; the threads are in threads.txt")
    return False


def main() -> None:
    label, minutes, budget, *options = sys.argv[1:]
    results = run_game.OUT / f"server-{label}"
    host_game, game = run_game.OUT / f"host-{label}", run_game.OUT / f"guest-{label}"
    if results.exists():
        shutil.rmtree(results)
    results.mkdir(parents=True)
    console = host_game / "console.txt"
    prepare_host(host_game)
    run_game.prepare(game, budget)
    set_options(game, SILENT)
    finished, host, client = False, None, None
    try:
        host = start_until("SWIFTHOST ready", host_game, results, [f"-Dswifthost.port={PORT}", f"-Dswifthost.console={console}"],
                           "ModHost", ("--quickPlaySingleplayer", "New World"), "-Xmx2048m")
        client = start_until("name=menu", game, results,
                             [f"-Dswiftbench.server={minutes}", f"-Dswiftbench.address=127.0.0.1:{PORT}", f"-Dswiftbench.console={console}",
                              "-Dswiftbench.far=true", *options], "ModGuest", (), "-Xmx4096m")
        finished = play(host, client, game, int(minutes), results / "memory.csv")
    finally:
        stop(client)
        stop(host)
    for name, folder in (("host", host_game), ("guest", game)):
        (results / f"log-{name}.txt").write_text(log_of(folder), encoding="utf-8")
        shutil.copy2(folder / "stdout.txt", results / f"stdout-{name}.txt")
        if (folder / "crash-reports").exists():
            shutil.copytree(folder / "crash-reports", results / f"crash-{name}")
    if (game / "pics").exists():
        shutil.copytree(game / "pics", results / "pics")
    print(f"== {label}: finished={finished}, results in {results}")
    sys.exit(0 if finished else 1)


if __name__ == "__main__":
    main()
