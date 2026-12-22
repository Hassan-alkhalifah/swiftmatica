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
    classpath = build.compile_classpath() + [build.CLASSES]
    package("swiftbench", HERE, classpath)
    package("swifthost", HERE / "host", classpath)


def package(name: str, folder: Path, classpath: list[Path]) -> None:
    classes = OUT / f"classes-{name}"
    build.javac(folder / "src", classes, classpath)
    with zipfile.ZipFile(OUT / f"{name}.jar", "w") as jar:
        for base in (classes, folder / "res"):
            for file in base.rglob("*"):
                if file.is_file():
                    jar.write(file, file.relative_to(base).as_posix())
    print("Built", OUT / f"{name}.jar")


if __name__ == "__main__":
    main()
