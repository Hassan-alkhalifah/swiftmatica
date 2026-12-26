# Study: why big schematics lag, and what changed

**Short answer.** In the test build, Litematica 0.29.2 froze the game for 3 seconds while loading and dropped to 52 FPS facing the
storage. With Swiftmatica 2.0 the longest frame after loading was 74 to 91 ms, and the same view ran at 197 to 252 FPS. The picture
stays the same, apart from two small differences listed below. Version 2.2 more than doubled the FPS of 2.1: 457 instead of 183 in the
test at 1920 × 1080 (see [Version 2.2](#version-22)).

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

## Minecraft 26.4.1 and version 2.1

The same build and scene with Litematica 0.30.2 and 13 client mods, no resource packs, on 2026-12-22:

| | Litematica alone | Version 2.1 |
|---|---|---|
| Runs | 2 | 2 |
| FPS facing the storage | 57 | 205 to 210 |
| Slowest 1% of frames there | 23.1 to 23.2 ms | 6.2 to 8.1 ms |
| FPS while turning | 319 to 321 | 425 to 436 |
| FPS in the first second | 5 | 64 to 69 |
| Longest frame after loading | 3,728 to 3,797 ms | 65 to 82 ms |
| With the shader pack Complementary Reimagined, facing the storage (1 run each) | 37 FPS | 47 FPS |

With a shader pack the kept models are switched off, so the gain is smaller. The mod lists differ, so compare the two columns with each
other and not with the 26.3 numbers above.

**Hidden overlay.** Litematica 0.30.2 adds the overlay's draw orders to a list in every frame but only empties it while the overlay
is shown. After 10 seconds with the overlay hidden, 31,406 old orders were waiting, and showing it again took two frames of 220 and
560 ms. With Swiftmatica 52 were waiting, and the first three frames took 7 to 11 ms (one run each, with both games open).

**In a bigger window.** In the recording for the video (1920 × 1080, the recorder running), the game's own counter showed 34 to 49
FPS without and 110 to 163 FPS with Swiftmatica inside the hall.

## Litematica 0.29.1 and version 2.1.1

CurseForge has Litematica 0.29.1 and MaLiLib 0.30.2 for Minecraft 26.3. Since 2.1.1 the same file works with those and with 0.29.2. One
run each on 26.3, on 2026-12-22:

| | Litematica 0.29.1 alone | Version 2.1.1 |
|---|---|---|
| FPS facing the storage, about 40 other mods | 71 | 252 |
| Longest frame after loading, about 40 other mods | 2,999 ms | 67 ms |
| FPS facing the storage, only the needed mods | 42 | 124 |
| Longest frame after loading, only the needed mods | 3,069 ms | 71 ms |

**What is different.** 0.29.1 draws the outlines of the overlay as thin lines, 0.29.2 as lines with a width. Swiftmatica draws what the
installed version expects.

**Old builds.** After the game's own conversion, 0.29.1 corrects walls, redstone, skulls, banners and signs in every old build and gets
some of them wrong. 0.29.2 only does that for builds from before 1.20. With 0.29.1 Swiftmatica skips this step for builds from 1.20
or newer and leaves older ones alone. The converted test files have the same content with both versions, apart from the empty entries
that 0.29.1 keeps for beds. With the step left on, the safety check refused the test files with redstone and walls.

## Version 2.2

Version 2.2 is about the overlay (the coloured boxes and lines over blocks that are missing or wrong) and about the moment of loading.
Same build and scene, this time with 41 other client mods, resource packs and a window of 1920 × 1080, on Minecraft 26.4.1 with
Litematica 0.30.2, on 2026-12-26:

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="images/speed-2.2-dark.svg">
  <img alt="Facing the storage: Litematica alone 53 FPS, version 2.1 183 FPS, version 2.2 457 FPS. Longest frame: 3,404 ms, 67 ms and 69 ms." src="images/speed-2.2-light.svg">
</picture>

| | Litematica alone | Version 2.1 | Version 2.2 |
|---|---|---|---|
| Runs | 3 | 3 | 3 |
| FPS facing the storage | 53 to 55 | 178 to 186 | 393 to 471 |
| Slowest 1% of frames there | 27.7 to 29.3 ms | 7.4 to 9.4 ms | 4.2 to 5.0 ms |
| FPS while turning | 216 to 238 | 281 to 307 | 420 to 441 |
| FPS in the first second | 5 to 6 | 50 to 52 | 62 to 68 |
| Longest frame after loading | 3,353 to 3,490 ms | 66 to 102 ms | 69 to 106 ms |
| Preparing item frames, per frame | 2.89 to 3.09 ms | 0.32 to 0.34 ms | 0.09 to 0.11 ms |
| Click on Load with a file from an older game version, not converted yet (1 run each) | The game stands still for 2.9 to 3.8 s | 4.6 s | 0.08 s; the build appears 6.5 s after the click |

The numbers per run are in [`data/speed-2.2.csv`](data/speed-2.2.csv). With only 13 other mods, one run each: 197 FPS with 2.1 and 714 FPS with 2.2 facing the storage. The
graphics card was 88% busy with 2.1 and 68% with 2.2, although it drew more than three times as many frames.

On Minecraft 26.3 with about 40 other mods, one run each:

| FPS facing the storage | Version 2.1.1 | Version 2.2 |
|---|---|---|
| Litematica 0.29.2 | 251 | 416 |
| Litematica 0.29.1 | 265 | 415 |

**What changed**

| Work | Version 2.1 | Version 2.2 |
|---|---|---|
| Reading the file after a click on Load | Inside the click. A file that was not converted yet stopped the game for seconds | On a background thread. The build appears where you stood when you clicked |
| Outlines of the overlay | Every block has its own 12 lines | Lines on the same edge are drawn once, and lines in a row become one. In the test build 2.85 million lines became 0.55 million |
| Sides of the overlay | One face for each side of each block | Faces of one colour next to each other become one, up to 16 × 16 blocks: 1.01 million became 0.37 million |
| Drawing | A new start for every part of the build | All parts in one go |
| Item frames | Frames with glass, ice, enchanted items or moving textures were built again every frame | Moving textures are kept too. For the others the preparation is done once, and only the drawing is left |
| First seconds | Shaders and code were prepared when the first build appeared | Prepared one small step at a time after joining a world. Chests and item frames are built for at most 3 ms per frame and kind |

**Two faults of Litematica 0.30.2 are gone with it.** Its outlines have a small notch in every line, because the corners of the lines are
joined in the order for squares, so far lines look dashed. And its coloured sides lie so close to the blocks that strips of
them go missing at some angles. Swiftmatica draws whole lines and puts the overlay 16 of the smallest depth steps in front of the blocks.

**Correction, version 2.2.1.** The lines of 2.2.0 were not whole everywhere. On floors and slopes seen at a flat angle, the nearer half of a
line lay behind the surface, so lines of one pixel lost up to every other stretch. A player saw it on a server; the picture check had missed it,
because it only compared with Litematica, which has the same fault. Now each half of a line gets the depth of the surface it lies on. In six
such views, 2.2.1 shows 16 to 27% more outline pixels than 2.2.0. The speed did not change measurably (3 runs each).

**With Litematica 0.29.1** the overlay is not joined. Its outlines are real lines of one pixel, and joined ones lost pixels in the picture check.

**Checks of 2.2**

| Check | Result |
|---|---|
| Unit tests | 140 of 140 on 26.4.1; 148 of 148 on 26.3, with Litematica 0.29.1 and with 0.29.2 |
| Block meshes against Litematica's own, 24 settings, on 26.4.1, on 26.3, and on 26.3 with Litematica 0.29.1 | 17.7, 17.7 and 11.4 million faces, no wrong buffer. Joined lines and faces are taken apart again and must cover the same places with the same colours in the same order |
| Pictures from 24 places inside the build and after 12 changes of the placement, old drawing against new | The same, apart from the wanted differences: far chests, whole lines, no missing strips |
| The same with Litematica 0.29.1 | The same, apart from far chests and the sides of items in far frames, which More Culling leaves out |
| New textures, and a shader pack switched on and off | The same picture as before |
| The buttons of the load menu, 7 cases (pressed twice, menu closed, player walks away, broken file and others) | The right result in all of them. One is the material list of a file with an unknown block: with Litematica 0.30.2 alone, or with 2.1.1, it ends the game |
| Going to the Nether while a file is being read | The build does not appear in the wrong world, and the player is told why |
| 16 minutes on a server on the same PC (26.3) | 9 rounds of flying, building, moving the placement and visiting the Nether, with 2 rejoins: no error, the FPS did not fall, and the Java memory stayed between 505 and 553 MB |

**Not done.** Builds that are already placed when you join a world are still read before the game goes on; converted files make that short.
The build is still made in columns of the full height.

## Mistakes in the earlier versions, fixed in 2.1

**Lost blocks.** Litematica reads every block it does not know as air. When an old build had blocks from a missing mod, 1.0.0 and 2.0.0
converted it and wrote that air into the file. Only the backup still had the blocks. A code review found this. Tested in 26.4.1 with
one renamed block type: before the fix it became air, with the fix the file is left as it is.

**Title screen.** 2.0.0 was meant to convert old builds on the title screen, but that failed with the error "Rendersystem called from
wrong thread" until a world had been joined. The tests had always joined a world first, so they did not show it. In the same test at
the title screen, 2.0.0 failed 5 of 5 times; 2.1.0 converted the file at the first try on 26.3 and on 26.4.1. On 26.3 the result has
the same content as the file converted inside a world.

**One broken file** stopped the conversion of all files after it, and was tried again forever. Now it is given up after three tries.

**Beds, fixed in 2.1.1.** Since Minecraft 26.2 the game stores no extra data for beds, so Litematica 0.29.2 and 0.30.2 drop those
entries. Up to 2.1.0 the safety check took that for a loss and refused every build with a bed from 26.1 or older. Nothing was damaged,
but those builds froze the game at every load. The check now ignores beds and still refuses a lost chest.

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

| Check | Result |
|---|---|
| Unit tests | 84 of 84 pass in 2.0, 95 of 95 in 2.1 (26.3: 93 of 93), 97 of 97 in 2.1.1 (26.3: 105 of 105, with each Litematica version) |
| Block meshes against Litematica's own, byte for byte, in 24 settings | 17.4 million faces, no wrong buffer |
| Same picture after placing and removing blocks, 10 views | Identical in every pixel |
| Same picture after 12 steps (layers, moving, rotating, mirroring, switching off and on, light) | 9 views identical, 2 differ in 33 and 166 of 409,920 pixels, 1 had moved by two pixels because the camera moved. The placing and removing steps were repeated and gave the row above |
| The released jar: same picture after changing layers, rotating, placing and removing blocks, 5 views | Identical in every pixel |
| Same picture after reloading textures | Identical |
| Version 2.1 on 26.4.1: block meshes against Litematica's own, 24 settings | 17.7 million faces, no wrong buffer |
| Version 2.1 on 26.4.1: same picture after 12 steps | 11 views identical. In 1 view 731 pixels differ by 1 of 255; two pictures of Litematica alone differ there by 1 too |
| Version 2.1 on 26.4.1 after reloading textures, and on 26.3 in 5 views | Identical in every pixel |
| Version 2.1.1 on 26.3 with Litematica 0.29.1: block meshes in 24 settings | 11.6 million faces, no wrong buffer |
| Version 2.1.1 on 26.3 with Litematica 0.29.1 and with 0.29.2: same picture after 12 steps | 12 of 12 views identical in every pixel with both |
| Real blocks that change 2 to 20 times per second | The picture follows as fast as before (longest wait 59 to 542 ms, before 47 to 535 ms) |

**Two differences are on purpose.** Schematic chests are visible as far as the blocks around them, where the game hides them after
64 blocks. Items in far frames keep all their sides, even when the More Culling mod simplifies them.

**Problems these checks found, now fixed.** The setting for fewer inner sides gave wrong block meshes. Real light together with
the modern ambient light setting failed. With Iris installed, background threads could write a wrong data format: 166 wrong buffers
in the test before the fix, none after it.

## Limits of this study

- **One PC, one build, one view.** Builds with few chests and item frames gain less.
- **Small window.** The numbers for 1.0 to 2.1.1 come from a window of 854 × 480, where the graphics card has little to do. Those for 2.2 come from
  1920 × 1080.
- **Few runs.** Two to four per version. Litematica alone loaded the original file; 1.0 and 2.0 loaded the file that the mod had
  already converted.
- **The speed numbers above are from single player.** On a server on the same PC, version 2.1.1 for Minecraft 26.3 ran for one hour (36 rounds
  of flying, building, moving the placement, visiting the Nether and rejoining, with a full set of mods). It logged no error, the FPS did not
  fall, and the number of Swiftmatica's own objects in memory stayed the same. The Java memory of the whole game grew from 503 to about 680 MB
  and then stopped, because up to 6 worlds stayed in memory instead of 2 or 3. What held them was not found: it did not happen again in a run
  of 6 rounds, and the only object of Swiftmatica that holds a world was not there at any of the 37 checks.
- **Changing worlds on a server** was measured in one run each, 14 trips to the Nether and 4 rejoins. The longest frame (median) after coming
  back was 2.3 seconds with Litematica alone and 0.08 seconds with Swiftmatica, and after rejoining 3.0 and 0.6 seconds. This test is only in the
  branch [`mc26.3`](https://github.com/Hassan-alkhalifah/swiftmatica/tree/mc26.3/tools/game-tests).
- **Shader packs were off.** With one on, Litematica 0.29.2 and 0.30.2 draw solid schematic blocks as torn black
  shapes, with or without this mod.
- **New name.** Run 4 of version 2.0 used the released jar. The other runs and checks used the last build before the mod was
  renamed; the compiled code of all 72 classes is the same.

## Repeat it

The test mod and the scripts are in [`tools/game-tests`](../tools/game-tests). `python docs/make_charts.py` draws the charts from the data.
