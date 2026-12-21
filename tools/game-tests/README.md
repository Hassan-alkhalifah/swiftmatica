# Game tests

These tests run inside the real game. They need Windows, a CurseForge profile with Litematica that was started at least once,
a saved world and a `.litematic` file. The profile is only read: every run gets its own game folder in `build/game-tests`.

```
python build.py
python tools/game-tests/build_tests.py
python tools/game-tests/run_game.py speed 4                      # speed with Swiftmatica
python tools/game-tests/run_game.py alone -                      # speed with Litematica alone
python tools/game-tests/run_game.py changes 4 -Dswiftbench.changes=true -Dswiftbench.far=true
python tools/game-tests/compare_pictures.py changes              # old drawing against new drawing
python tools/game-tests/run_game.py mesh 4 -Dswiftbench.mesh=true -Dswiftbench.share=1/1
python tools/game-tests/run_game.py edits 4 -Dswiftbench.stress=true
```

| Test | Option | What it checks |
|---|---|---|
| `SwiftBench` | none | Frame times while a build loads, while turning, and while facing the storage |
| `MeshCheck` | `mesh` | Block meshes from the background threads, byte for byte against Litematica's own, in 24 settings |
| `EditStress` | `stress` | How fast the picture follows blocks that keep changing |
| `Changes` | `changes` | The same picture after layers, moving, rotating, mirroring, placing and removing blocks |

Run speed tests one at a time and with no other game open.
