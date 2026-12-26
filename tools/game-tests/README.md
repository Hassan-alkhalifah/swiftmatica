# Game tests

These tests run inside the real game. They need Windows, a mods folder with Litematica, a saved world and a `.litematic` file from an
older game version. Those are only read: every run gets its own game folder in `build/game-tests`.

```
python build.py
python tools/game-tests/build_tests.py
python tools/game-tests/run_game.py speed 4                      # speed with Swiftmatica
python tools/game-tests/run_game.py alone -                      # speed with Litematica alone
python tools/game-tests/run_game.py changes 4 -Dswiftbench.changes=true -Dswiftbench.far=true
python tools/game-tests/compare_pictures.py changes              # old drawing against new drawing
python tools/game-tests/run_game.py mesh 4 -Dswiftbench.mesh=true -Dswiftbench.share=1/1
python tools/game-tests/run_game.py edits 4 -Dswiftbench.stress=true
python tools/game-tests/run_game.py queue 4 -Dswiftbench.queue=true
python tools/game-tests/run_game.py level 4 -Dswiftbench.pic=true -Dswiftbench.scene=level -Dswiftbench.flip=both -Dswiftbench.shotSeconds=1.7
python tools/game-tests/run_game.py click 4 -Dswiftbench.click=true
python tools/game-tests/run_game.py inside 4 -Dswiftbench.pic=true -Dswiftbench.scene=lines -Dswiftbench.flip=both
MAIN_MENU=1 python tools/game-tests/run_game.py menu 4            # does the upgrade work before a world is joined?
python tools/game-tests/run_server_test.py hour 60 4              # an hour on a server on this PC
python tools/game-tests/run_server_test.py worlds 5 - -Dswiftbench.worlds=true -Dswiftbench.last=14
```

| Test | Option | What it checks |
|---|---|---|
| `SwiftBench` | none | Frame times while a build loads, while turning, and while facing the storage |
| `MeshCheck` | `mesh` | Block meshes from the background threads, byte for byte against Litematica's own, in 24 settings |
| `EditStress` | `stress` | How fast the picture follows blocks that keep changing |
| `QueueCheck` | `queue` | 26.4 only: how many overlay draw orders wait while the overlay is hidden, and how long showing it again takes |
| `VideoFlight` | `video` | Nothing: the same camera flight in every run, for recording a video |
| `Changes` | `changes` | The same picture after layers, moving, rotating, mirroring, placing and removing blocks |
| `PictureCheck` | `pic` | The same picture from 24 places inside the build (with `scene=lines`), old drawing against new drawing |
| `PictureCheck` | `pic`, `scene=level` | Floors and slopes at a flat angle, where outlines must stay whole lines |
| `LoadClicks` | `click` | Presses the real buttons of the load menu: how long the game stands still, and whether the right thing comes out |
| `SlowFrames` | `slowFrames` | Nothing: prints what the game was doing in frames that took too long |
| `ColumnLog` | `columns` | Nothing: prints when the picture or the blocks of a chunk column are replaced (from second `columnsFrom` on) |
| `ServerRun` | `run_server_test.py` | A long game on a server: frame times, memory, objects that pile up, and the picture at the start and the end |

`MODS_DIR=<folder>` picks another mods folder, for example one with an older Litematica. `build_tests.py` compiles against the
Litematica in that folder, so run it again with the same setting.

`run_server_test.py` needs no server program: a second small game with only the `host` mod opens its world on 127.0.0.1, without account
checks and only for this PC. `-Dswiftbench.first=<round>` and `-Dswiftbench.last=<round>` play chosen rounds and save the memory of the
game as `worlds.hprof` in its game folder. `-Dswiftbench.worlds=true` leaves out everything except the changes of world.

More options, each with `-Dswiftbench.` in front:

- `flip` is what a picture test switches between "old" and "new": `keepModels` (default), `optimizeDrawing`, `both` or `none`. With `none`
  it takes the pictures of one version only, and `compare_pictures.py <run> <other run>` compares two versions.
- `steps` picks the steps of `changes`, for example `start,reload` for new textures or `start,shadersOn,shadersOff` (needs `SHADER`).
- `shotSeconds` is the time for each picture (default 0.4). Every switch builds all columns again, so use 2.5 when parts seem to be missing.
- `clickWorlds=true` with `click`: goes to the Nether while the file is being read. The build must not appear there.
- `share=1/2` and `share=2/2` split the mesh test, so that two games can do it at the same time.

`LITEMATICA_SET=Visuals.enableSchematicOverlay=false` changes settings of Litematica for one run, several with commas between them.
`MOD_EXTRA` does the same for this mod, and `GAME_DIR` names the game folder, which two games at the same time need.

Run speed tests one at a time and with no other game open. `SHADER=<zip>` turns on a shader pack. A run that does not finish leaves
its exit code or a thread dump in `build/game-tests`.
