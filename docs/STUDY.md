# Study: why big schematics lag, and what changed

**Short answer.** In the test build, Litematica 0.29.2 froze the game for 3 seconds while loading and dropped to 52 FPS facing the
storage. With Swiftmatica 2.0 the longest frame after loading was 74 to 91 ms, and the same view ran at 197 to 252 FPS. The picture
stays the same, apart from two small differences listed below.

## The test

| | |
|---|---|
| Build | A storage system: 204 × 106 × 196 blocks, 387,232 blocks, 4,482 chests, 4,856 hoppers, 746 item frames |
| File | Saved in an older game version (data version 4903, the game uses 5023) |
| Game | Minecraft 26.3, Fabric loader 0.20.1, Litematica 0.29.2, about 40 client mods (Sodium, Iris without a shader pack, More Culling and others) |
| PC | Ryzen 5 5600X, GeForce RTX 5070, 32 GB memory, 4 GB for the game |
| Settings | View distance 26, no frame limit, window of 854 × 480 |
| Scene | Load the build, stand still for 4 seconds, turn around once in 8 seconds, then face the storage for 8 seconds |

Every run used a new game folder and the same spot in the same world. Only one game was open at a time.

## Speed

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="images/speed-dark.svg">
  <img alt="Facing the storage: Litematica alone 52 FPS, version 1.0 72 FPS, version 2.0 231 FPS. Longest frame: 2,979 ms, 150 ms and 86 ms." src="images/speed-light.svg">
</picture>

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="images/seconds-dark.svg">
  <img alt="Frames per second in the 20 seconds after loading, for Litematica alone, version 1.0 and version 2.0." src="images/seconds-light.svg">
</picture>

| | Litematica alone | Version 1.0 | Version 2.0 |
|---|---|---|---|
| Runs | 3 | 2 | 4 |
| FPS facing the storage | 52 to 53 | 71 to 73 | 197 to 252 |
| Slowest 1% of frames there | 28.9 to 29.5 ms | 21.7 to 22.3 ms | 6.7 to 9.7 ms |
| FPS while turning | 191 to 213 | 187 to 220 | 256 to 299 |
| FPS in the first second | 5 to 6 | 12 to 17 | 51 to 56 |
| Longest frame after loading | 2,832 to 3,114 ms | 119 to 180 ms | 74 to 91 ms |
| Preparing chests, per frame | 5.81 to 6.17 ms | 2.29 to 2.45 ms | 0.03 to 0.04 ms |
| Preparing item frames, per frame | 3.15 to 3.34 ms | 2.34 to 2.35 ms | 0.29 to 0.40 ms |

The storage rows cover the last 6 seconds of the scene. The charts show the middle value of the runs. All numbers per run are in [`data/speed.csv`](data/speed.csv) and
[`data/per-second.csv`](data/per-second.csv).

## The differences

| Work | Litematica alone | Version 1.0 | Version 2.0 |
|---|---|---|---|
| Builds from an older game version | Converted at every load while the game stands still, about 3 s here | Converted once in the background, with a backup | Same as 1.0 |
| New parts of the build | All built in one frame (default setting) | New ones start only in the first 4 ms of a frame | Built by 1 to 3 background threads. The old picture stays until the new one is ready |
| Chests, shulker boxes, decorated pots | Every one is checked, and visible ones are built again, every frame | Off-screen parts are skipped | Built once and kept on the graphics card |
| Item frames | Searched in the whole build, then built again every frame | Found directly | Built once and kept, except items that move or change (clocks, compasses, maps, player heads) and see-through ones |

**Why it was slow.** Facing the storage, Litematica spent about 9 of its 19 ms per frame on preparing chests and item frames that
had not changed since the last frame. Building the blocks of one 16 × 16 column took 1 to 68 ms on the game's main thread. In 2.0
the main thread only takes a copy of the needed data (0.07 to 4.9 ms per column), and the rest happens in the background.

## Is the picture still right?

![The same view drawn by Litematica and by Swiftmatica](images/same-picture.png)

| Check | Result |
|---|---|
| Unit tests | 84 of 84 pass |
| Block meshes against Litematica's own, byte for byte, in 24 settings | 17.4 million faces, no wrong buffer |
| Same picture after placing and removing blocks, 10 views | Identical in every pixel |
| Same picture after 12 steps (layers, moving, rotating, mirroring, switching off and on, light) | 9 views identical, 2 differ in 33 and 166 of 409,920 pixels, 1 had moved by two pixels because the camera moved. The placing and removing steps were repeated and gave the row above |
| The released jar: same picture after changing layers, rotating, placing and removing blocks, 5 views | Identical in every pixel |
| Same picture after reloading textures | Identical |
| Real blocks that change 2 to 20 times per second | The picture follows as fast as before (longest wait 59 to 542 ms, before 47 to 535 ms) |

**Two differences are on purpose.** Schematic chests are visible as far as the blocks around them, where the game hides them after
64 blocks. Items in far frames keep all their sides, even when the More Culling mod simplifies them.

**Problems these checks found, now fixed.** The setting for fewer inner sides gave wrong block meshes. Real light together with
the modern ambient light setting failed. With Iris installed, background threads could write a wrong data format: 166 wrong buffers
in the test before the fix, none after it.

## Limits of this study

- **One PC, one build, one view.** Builds with few chests and item frames gain less.
- **Small window.** At 854 × 480 the graphics card has little to do. In full screen the FPS will be lower and the gain can be smaller.
- **Few runs.** Two to four per version. Litematica alone loaded the original file; 1.0 and 2.0 loaded the file that the mod had
  already converted.
- **Single player only.** It has not been tested on a multiplayer server.
- **Shader packs were off.** With one on, Litematica 0.29.2 draws solid schematic blocks as torn black shapes, with or without this mod.
- **New name.** Run 4 of version 2.0 used the released jar. The other runs and checks used the last build before the mod was
  renamed; the compiled code of all 72 classes is the same.

## Repeat it

The test mod and the scripts are in [`tools/game-tests`](../tools/game-tests). `python docs/make_charts.py` draws the charts from the data.
