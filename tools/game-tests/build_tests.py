"""Compiles the test mod against the mod that `python build.py` just built. usage: build_tests.py"""
import sys
import zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parents[1]))
import build

OUT = build.BUILD / "game-tests"


def main() -> None:
    build.check_setup()
    build.javac(HERE / "src", OUT / "classes", build.compile_classpath() + [build.CLASSES])
    with zipfile.ZipFile(OUT / "swiftbench.jar", "w") as jar:
        for base in (OUT / "classes", HERE / "res"):
            for file in base.rglob("*"):
                if file.is_file():
                    jar.write(file, file.relative_to(base).as_posix())
    print("Built", OUT / "swiftbench.jar")


if __name__ == "__main__":
    main()
