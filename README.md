# Schematic Fast Load

A small client-side Fabric mod for Minecraft 26.3 that stops Litematica from freezing the game when a build is loaded.
It needs Litematica 0.29.x and MaLiLib 0.30.3 or newer. The server does not need it.

## What it does

1. **Removes the freeze.** Builds saved in an older game version are converted every time they load, and the game stands
   still while that happens. This mod converts each file once, in the background, and saves the result. The original is
   copied to `config/schematicfastload/backups` first, and the new file is checked before it replaces the old one.
2. **Spreads out the building of the picture.** Litematica prepares every new part of the build in one frame. This mod
   stops starting new parts after 4 ms per frame.
3. **Draws big storage builds faster.** It skips chests that are off screen and finds item frames without searching the
   whole build each time. The picture stays the same.

## Settings

`config/schematicfastload.properties`, created on first start with an explanation of each setting.

## Undo

Remove the jar from the mods folder. To get an original build back, copy it from `config/schematicfastload/backups`
to `schematics`. A converted file only opens in Minecraft 26.3 or newer, so send friends on older versions the backup.

## Build

`python build.py` compiles, runs the tests and makes the jar in `build/libs`. Add `--install` to also copy it into the
CurseForge profile.
