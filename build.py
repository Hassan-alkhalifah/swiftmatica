"""Build Swiftmatica without Gradle: compile, run the JUnit tests, package the mod jar.

Minecraft 26.x ships unobfuscated, so the mod compiles straight against the installed game, Litematica
and MaLiLib jars. Usage:  python build.py            (build + test)
                          python build.py --install  (also copy the jar into the profile's mods folder)
Set MINECRAFT_INSTALL, MODS_DIR and JAVA_HOME_25 as environment variables, or in build.local.json (not in git).
OLDER_MODS_DIR is optional: a folder with the oldest Litematica and MaLiLib that the mod supports. The tests then run with those too.
"""
import hashlib
import json
import os
import shutil
import subprocess
import sys
import urllib.request
import zipfile
from pathlib import Path
from typing import NoReturn

ROOT = Path(__file__).resolve().parent
LOCAL_FILE = ROOT / "build.local.json"
LOCAL = json.loads(LOCAL_FILE.read_text(encoding="utf-8")) if LOCAL_FILE.exists() else {}


def setting(name: str, default: str | Path = "") -> Path:
    return Path(os.environ.get(name) or LOCAL.get(name) or default)


INSTALL = setting("MINECRAFT_INSTALL", Path.home() / "curseforge" / "minecraft" / "Install")
MODS_DIR = setting("MODS_DIR", INSTALL / "mods")
OLDER_MODS_DIR = os.environ.get("OLDER_MODS_DIR") or LOCAL.get("OLDER_MODS_DIR")
JAVA_HOME = setting("JAVA_HOME_25", os.environ.get("JAVA_HOME", ""))
GAME_VERSION = "26.3"
LOADER_VERSION = "0.20.1"
LOADER_VERSION_ID = f"fabric-loader-{LOADER_VERSION}-{GAME_VERSION}"
JUNIT_VERSION = "6.1.3"
JUNIT_SHA256 = "e62b96ac475dbcde8599ea905d088f65d90778f86e259b856a49fa5c4ea256ec"
JUNIT_JAR = ROOT / "tools" / f"junit-platform-console-standalone-{JUNIT_VERSION}.jar"
JUNIT_URL = f"https://repo1.maven.org/maven2/org/junit/platform/junit-platform-console-standalone/{JUNIT_VERSION}/{JUNIT_JAR.name}"
FABRIC_API_MODULES = ("fabric-lifecycle-events-v1-", "fabric-api-base-", "fabric-rendering-v1-", "fabric-renderer-api-v1-")
OFFSET_SHADERS = ("entity", "item")

BUILD = ROOT / "build"
CLASSES = BUILD / "classes"
TEST_CLASSES = BUILD / "test-classes"
DEPS = BUILD / "deps"
GENERATED = BUILD / "generated"


def fail(message: str) -> NoReturn:
    print(f"BUILD FAILED: {message}")
    sys.exit(1)


def check_setup() -> None:
    if not (JAVA_HOME / "bin").is_dir():
        fail("set JAVA_HOME_25 to the folder of a JDK 25")
    for name, folder in (("MINECRAFT_INSTALL", INSTALL / "versions"), ("MODS_DIR", MODS_DIR)):
        if not folder.is_dir():
            fail(f"{folder} does not exist; set {name}")


def fetch_junit() -> None:
    """Downloaded once and checked, so the repository holds no binary."""
    if not JUNIT_JAR.exists():
        JUNIT_JAR.parent.mkdir(parents=True, exist_ok=True)
        with urllib.request.urlopen(JUNIT_URL, timeout=60) as response:
            JUNIT_JAR.write_bytes(response.read())
    if hashlib.sha256(JUNIT_JAR.read_bytes()).hexdigest() != JUNIT_SHA256:
        JUNIT_JAR.unlink()
        fail("the downloaded JUnit jar has the wrong checksum")


def library_jars(version_json: Path) -> list[Path]:
    data = json.loads(version_json.read_text(encoding="utf-8"))
    jars = []
    for lib in data.get("libraries", []):
        if "natives" in lib["name"] or lib.get("rules"):
            continue
        artifact = lib.get("downloads", {}).get("artifact")
        if artifact:
            jars.append(INSTALL / "libraries" / artifact["path"])
        else:
            group, name, version = lib["name"].split(":")[:3]
            jars.append(INSTALL / "libraries" / Path(*group.split(".")) / name / version / f"{name}-{version}.jar")
    return jars


def mod_jar(prefix: str, folder: Path = MODS_DIR) -> Path:
    matches = sorted(p for p in folder.glob(prefix + "*.jar"))
    if not matches:
        fail(f"no {prefix}*.jar in {folder}")
    return matches[-1]


def fabric_api_modules() -> list[Path]:
    DEPS.mkdir(parents=True, exist_ok=True)
    out = []
    with zipfile.ZipFile(mod_jar("fabric-api-")) as bundle:
        for entry in bundle.namelist():
            name = entry.rsplit("/", 1)[-1]
            if entry.startswith("META-INF/jars/") and name.startswith(FABRIC_API_MODULES):
                target = DEPS / name
                target.write_bytes(bundle.read(entry))
                out.append(target)
    if len(out) != len(FABRIC_API_MODULES):
        fail(f"expected {len(FABRIC_API_MODULES)} Fabric API modules, found {[p.name for p in out]}")
    return out


def mixin_extras() -> Path:
    """MixinExtras ships inside the Fabric loader jar, so the game always has it; javac needs it unpacked."""
    loader = INSTALL / "libraries" / "net" / "fabricmc" / "fabric-loader" / LOADER_VERSION
    DEPS.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(loader / f"fabric-loader-{LOADER_VERSION}.jar") as bundle:
        names = [n for n in bundle.namelist() if n.startswith("META-INF/jars/mixinextras-fabric-")]
        if len(names) != 1:
            fail(f"expected one MixinExtras jar inside the Fabric loader, found {names}")
        target = DEPS / names[0].rsplit("/", 1)[-1]
        target.write_bytes(bundle.read(names[0]))
    return target


def compile_classpath(litematica_folder: Path = MODS_DIR) -> list[Path]:
    jars = [INSTALL / "versions" / GAME_VERSION / f"{GAME_VERSION}.jar"]
    jars += library_jars(INSTALL / "versions" / GAME_VERSION / f"{GAME_VERSION}.json")
    jars += library_jars(INSTALL / "versions" / LOADER_VERSION_ID / f"{LOADER_VERSION_ID}.json")
    jars += [mod_jar("litematica-fabric-", litematica_folder), mod_jar("malilib-fabric-", litematica_folder)]
    jars += fabric_api_modules() + [mixin_extras()]
    missing = [str(j) for j in jars if not j.exists()]
    if missing:
        fail("missing jars:\n  " + "\n  ".join(missing))
    return jars


def run(cmd: list[object]) -> None:
    result = subprocess.run([str(c) for c in cmd], check=False)
    if result.returncode != 0:
        fail(f"{Path(str(cmd[0])).name} exited with {result.returncode}")


def javac(sources_dir: Path, out_dir: Path, classpath: list[Path]) -> None:
    sources = sorted(sources_dir.rglob("*.java"))
    if out_dir.exists():
        shutil.rmtree(out_dir)
    out_dir.mkdir(parents=True)
    argfile = BUILD / f"{out_dir.name}-sources.txt"
    argfile.write_text("\n".join(f'"{s.as_posix()}"' for s in sources), encoding="utf-8")
    run([JAVA_HOME / "bin" / "javac", "--release", "25", "-encoding", "UTF-8", "-Xlint:all,-processing,-classfile",
         "-proc:none", "-cp", os.pathsep.join(map(str, classpath)), "-d", out_dir, f"@{argfile}"])


def generate_shaders() -> None:
    """Copies the game's model shaders with ModelOffset added to the position, so one kept mesh can be drawn anywhere."""
    out = GENERATED / "assets" / "swiftmatica" / "shaders" / "core"
    out.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(INSTALL / "versions" / GAME_VERSION / f"{GAME_VERSION}.jar") as game:
        for name in OFFSET_SHADERS:
            source = game.read(f"assets/minecraft/shaders/core/{name}.vsh").decode("utf-8").replace("\r\n", "\n")
            for old, new in (
                ("void main() {\n", "void main() {\n    vec3 offsetPosition = Position + ModelOffset;\n"),
                ("vec4(Position, 1.0)", "vec4(offsetPosition, 1.0)"),
                ("fog_spherical_distance(Position)", "fog_spherical_distance(offsetPosition)"),
                ("fog_cylindrical_distance(Position)", "fog_cylindrical_distance(offsetPosition)"),
            ):
                if source.count(old) != 1:
                    fail(f"{name}.vsh changed in this game version: expected exactly one {old!r}")
                source = source.replace(old, new)
            (out / f"{name}.vsh").write_text(source, encoding="utf-8", newline="\n")


def package() -> Path:
    fabric_mod = json.loads((ROOT / "src" / "main" / "resources" / "fabric.mod.json").read_text(encoding="utf-8"))
    jar = BUILD / "libs" / f"{fabric_mod['id']}-{fabric_mod['version']}+mc{GAME_VERSION}.jar"
    jar.parent.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(jar, "w", zipfile.ZIP_DEFLATED) as z:
        for base in (CLASSES, GENERATED, ROOT / "src" / "main" / "resources"):
            for f in sorted(base.rglob("*")):
                if f.is_file():
                    z.write(f, f.relative_to(base).as_posix())
        for name in ("LICENSE", "LICENSE-LGPL-3.0", "LICENSE-GPL-3.0"):
            z.write(ROOT / name, name)
    return jar


def run_tests(classpath: list[Path]) -> None:
    print("Testing with", ", ".join(j.name for j in classpath if j.name.startswith(("litematica-", "malilib-"))))
    run([JAVA_HOME / "bin" / "java", "-jar", JUNIT_JAR, "execute", "--disable-banner", "--details=summary",
         "--fail-if-no-tests", "--class-path", os.pathsep.join(map(str, classpath + [CLASSES, GENERATED, TEST_CLASSES])),
         "--scan-class-path", TEST_CLASSES])


def main() -> None:
    check_setup()
    fetch_junit()
    classpath = compile_classpath()
    generate_shaders()
    javac(ROOT / "src" / "main" / "java", CLASSES, classpath)
    javac(ROOT / "src" / "test" / "java", TEST_CLASSES, classpath + [CLASSES, JUNIT_JAR])
    run_tests(classpath)
    if OLDER_MODS_DIR:
        run_tests(compile_classpath(Path(OLDER_MODS_DIR)))
    jar = package()
    print(f"Built {jar}")
    if "--install" in sys.argv:
        for pattern in ("swiftmatica-*.jar", "schematicfastload-*.jar"):  # 1.0 had the second name
            for old in MODS_DIR.glob(pattern):
                old.unlink()
        shutil.copy2(jar, MODS_DIR / jar.name)
        print(f"Installed into {MODS_DIR}")


if __name__ == "__main__":
    main()
