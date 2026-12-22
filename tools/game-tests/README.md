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
MAIN_MENU=1 python tools/game-tests/run_game.py menu 4            # does the upgrade work before a world is joined?
```

| Test | Option | What it checks |
|---|---|---|
| `SwiftBench` | none | Frame times while a build loads, while turning, and while facing the storage |
| `MeshCheck` | `mesh` | Block meshes from the background threads, byte for byte against Litematica's own, in 24 settings |
| `EditStress` | `stress` | How fast the picture follows blocks that keep changing |
| `QueueCheck` | `queue` | 26.4 only: how many overlay draw orders wait while the overlay is hidden, and how long showing it again takes |
| `VideoFlight` | `video` | Nothing: the same camera flight in every run, for recording a video |
| `Changes` | `changes` | The same picture after layers, moving, rotating, mirroring, placing and removing blocks |

`MODS_DIR=<folder>` picks another mods folder, for example one with an older Litematica. `build_tests.py` compiles against the
Litematica in that folder, so run it again with the same setting.

Run speed tests one at a time and with no other game open. `SHADER=<zip>` turns on a shader pack. A run that does not finish leaves
its exit code or a thread dump in `build/game-tests`.
