# Swiftmatica

A small Fabric mod that makes [Litematica](https://github.com/sakura-ryoko/litematica) load and draw big schematics faster.
It is an add-on: you still need Litematica, and the server does not need anything.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/speed-dark.svg">
  <img alt="Facing the storage: Litematica alone 52 FPS, version 1.0 72 FPS, version 2.0 231 FPS. Longest frame: 2,979 ms, 150 ms and 86 ms." src="docs/images/speed-light.svg">
</picture>

Measured with one storage build (387,232 blocks, 4,482 chests, 746 item frames) on one PC in a small window. The
[study](docs/STUDY.md) has all numbers, the differences between the versions, the picture checks and the limits.

## What it does

- **No freeze when loading.** Builds from an older game version are converted once in the background, not at every load. The
  original is kept as a backup.
- **Smooth loading.** The picture of the build is made on background threads while you play.
- **More FPS near storage.** Chests, shulker boxes, decorated pots and item frames are built once and kept on the graphics card.
  Litematica builds them again for every frame.

## Install

1. You need Minecraft 26.3, Fabric loader 0.20.1 or newer, Fabric API, Litematica 0.29.2 (or a newer 0.29) and MaLiLib 0.30.3 (or a newer 0.30).
2. Download the jar from [Releases](https://github.com/Hassan-alkhalifah/swiftmatica/releases) and put it into your `mods` folder.
3. After the first start, wait about 15 seconds on the title screen if your builds come from an older game version.

With Litematica 0.30 or newer the game will not start until this mod is updated or removed. That is on purpose, because the mod
changes parts of Litematica that can be different there.

## Good to know

- **Shader packs:** with one on, Litematica 0.29.2 draws solid schematic blocks as torn black shapes. This happens without this mod
  too. Turn the shader pack off while you build from a schematic.
- **Two small differences:** schematic chests are visible as far as the blocks around them, and items in far frames keep all their sides.
- **Converted builds** only open in Minecraft 26.3 or newer. Send friends on older versions the file from the backup folder.
- **Not tested on a multiplayer server yet.** If something looks wrong, please open an issue.

## Settings

`config/swiftmatica.properties` is created on the first start and explains every setting. The two big parts have an off switch each:
`backgroundMeshing=false` and `keepModels=false`. Restart the game after a change.

## Remove it

Delete the jar from the `mods` folder. The original builds are in `config/swiftmatica/backups`; copy them back to `schematics` if you
want them.

## Build it yourself

You need Python 3.10 or newer, a JDK 25, and a game folder with Fabric loader 0.20.1 for 26.3 that was started at least once.

```
set MINECRAFT_INSTALL=C:\path\to\the\folder\with\versions\and\libraries
set MODS_DIR=C:\path\to\a\mods\folder\with\litematica\malilib\and\fabric-api
set JAVA_HOME_25=C:\path\to\jdk-25
python build.py
```

This compiles the mod, runs the unit tests and writes the jar to `build/libs`.

## Versions

- **2.0.0** Background threads for the block meshes, kept chests and item frames, new name.
- **1.0.0** Conversion in the background, a time limit per frame, off-screen chests skipped. It was called Schematic Fast Load.

[See every changed line between 1.0.0 and 2.0.0.](https://github.com/Hassan-alkhalifah/swiftmatica/compare/v1.0.0...v2.0.0)

## Credits and license

Litematica is by masa, and the 26.x versions are kept alive by sakura-ryoko and the community. Swiftmatica is not part of
Litematica and not affiliated with its authors, Mojang or Microsoft. The code was written with AI tools (Claude and OpenAI Codex) and checked
in the game as the study describes.

- MIT ([`LICENSE`](LICENSE)) for everything except the next two points.
- LGPL 3.0 ([`LICENSE-LGPL-3.0`](LICENSE-LGPL-3.0), [`LICENSE-GPL-3.0`](LICENSE-GPL-3.0)) for the files in the `fi/dy/masa/litematica`
  folders, because they are based on Litematica's own drawing code.
- The jar also contains two of Minecraft's vertex shaders with a small change. The build makes them from your own game files, and
  they stay under Mojang's terms.
