# Swiftmatica

A small Fabric mod that makes [Litematica](https://github.com/sakura-ryoko/litematica) load and draw big schematics faster.
It is an add-on: you still need Litematica, and the server does not need anything.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/images/speed-2.2-dark.svg">
  <img alt="Facing the storage: Litematica alone 53 FPS, version 2.1 183 FPS, version 2.2 457 FPS. Longest frame: 3,404 ms, 67 ms and 69 ms." src="docs/images/speed-2.2-light.svg">
</picture>

Measured with one storage build (387,232 blocks, 4,482 chests, 746 item frames) on one PC at 1920 × 1080, on Minecraft 26.4.1 with 41
other mods. The [study](docs/STUDY.md) has all numbers, the differences between the versions, the picture checks and the limits.

## What it does

- **No freeze when loading.** After a click on Load the file is read in the background while you keep playing. Builds from an older
  game version are converted once, not at every load. The original is kept as a backup.
- **Smooth loading.** The picture of the build is made on background threads while you play.
- **More FPS near storage.** Chests, shulker boxes, decorated pots and item frames are built once and kept on the graphics card.
  Litematica builds them again for every frame.
- **A lighter overlay.** Lines and coloured faces next to each other are joined, and all parts of the build are drawn in one go. On 26.4.1
  this also repairs two drawing faults: dashed-looking outlines and missing strips of colour.
- **No freeze when you show the overlay again** (26.4 only). While the overlay is hidden, Litematica 0.30.2 collects old draw
  orders and works through all of them when you show it again. Swiftmatica clears them.

## Install

1. Pick the file for your game. You also need Fabric loader 0.20.1 or newer and Fabric API.

   | Minecraft | File | Litematica | MaLiLib |
   |---|---|---|---|
   | 26.4.1 (26.4 is allowed, but not tested) | `swiftmatica-2.2.1+mc26.4.1.jar` | 0.30.2 or a newer 0.30 | 0.31.1 or a newer 0.31 |
   | 26.3 | `swiftmatica-2.2.1+mc26.3.jar` | 0.29.1 or a newer 0.29 | 0.30.2 or a newer 0.30 |

2. Download it from [Releases](https://github.com/Hassan-alkhalifah/swiftmatica/releases) and put it into your `mods` folder.
3. If your builds come from an older game version, wait about 15 seconds on the title screen after the first start.

With any other Litematica version the game will not start until this mod is updated or removed. That is on purpose, because the mod
changes parts of Litematica that can be different there.

## Good to know

- **Shader packs:** with one on, Litematica 0.29.2 and 0.30.2 draw solid schematic blocks as torn black shapes. This happens without
  this mod too. Turn the shader pack off while you build from a schematic.
- **Two small differences:** schematic chests are visible as far as the blocks around them, and items in far frames keep all their sides.
- **Converted builds** only open in the game version you converted them with, or a newer one. Send friends on older versions the file
  from the backup folder.
- **Builds with blocks from a mod you do not have** are not converted. They load as slowly as before, but nothing is lost.
- **Builds from before Minecraft 1.16** are converted once you are in a world, because Litematica needs a world to correct their walls
  and redstone.
- **Builds from before Minecraft 1.20** are not converted with Litematica 0.29.1, because it changes some of their blocks wrongly. Use
  0.29.2 for them.
- **Litematica 0.29.1** draws its outlines in another way, so there the lines and faces of the overlay are not joined.
- **Multiplayer:** on 26.3, version 2.1.1 was tried for one hour and 2.2.0 for 16 minutes on a test server on one PC, with a full set of mods: no
  errors from it, and the FPS did not fall. It was not tried with many players yet. If something looks wrong, please open an issue.

## Settings

`config/swiftmatica.properties` is created on the first start and explains every setting. Each part has an off switch: `optimizeDrawing`,
`keepModels`, `backgroundMeshing` and `backgroundLoading`. Restart the game after a change.

## Remove it

Delete the jar from the `mods` folder. The original builds are in `config/swiftmatica/backups`; copy them back to `schematics` if you
want them.

## Build it yourself

You need Python 3.10 or newer, a JDK 25, and a game folder with Fabric loader 0.20.1 for 26.3 that was started at least once. This
is the code for Minecraft 26.3; the newest version is in the branch [`main`](https://github.com/Hassan-alkhalifah/swiftmatica).

```
set MINECRAFT_INSTALL=C:\path\to\the\folder\with\versions\and\libraries
set MODS_DIR=C:\path\to\a\mods\folder\with\litematica\malilib\and\fabric-api
set JAVA_HOME_25=C:\path\to\jdk-25
python build.py
```

This compiles the mod, runs the unit tests and writes the jar to `build/libs`.

## Versions

- **2.2.1** Outlines on floors and slopes are whole lines now. Seen at a flat angle, up to half of each line was missing. Litematica
  alone has this fault too. With Litematica 0.29.1 nothing changes here.
- **2.2.0** Much faster near big builds: 457 instead of 183 FPS in the test above.
  - The file is read in the background after a click on Load, also when it was not converted yet.
  - The outlines and coloured faces of the overlay are joined, and all parts of a build are drawn in one go.
  - More kinds of item frames are kept, and the first seconds after loading are smoother.
  - Fixed: outlines looked dashed on 26.4.1, and strips of the overlay colour could be missing. Both come from Litematica.
- **2.1.1** Works with Litematica 0.29.1 and MaLiLib 0.30.2 too, the versions for 26.3 on CurseForge. Builds with a bed from
  Minecraft 26.1 or older are now converted; before, the bed stopped it and they froze the game at every load.
- **2.1.0** Minecraft 26.4.1, and three fixes for the conversion of old builds:
  - An old build with blocks from a missing mod lost those blocks when it was converted; only the backup still had them. Such builds
    are now left as they are. If you used 1.0.0 or 2.0.0 with such a build, copy it back from `config/swiftmatica/backups`
    (1.0.0: `config/schematicfastload/backups`).
  - The conversion failed on the title screen until you had joined a world.
  - One broken file stopped the conversion of all others.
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
