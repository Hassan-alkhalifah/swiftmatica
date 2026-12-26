"""usage: compare_pictures.py <label> [other label]: per view, how much two old-way pictures differ (noise) and how much the new
way differs. With another label: how much the pictures of two runs differ, for what can only be changed by starting again."""
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
from PIL import Image

RESULTS = Path(__file__).resolve().parents[2] / "build/game-tests"
folder = RESULTS / f"pics-{sys.argv[1]}"
other = RESULTS / f"pics-{sys.argv[2]}" if len(sys.argv) > 2 else None
THRESHOLD = 8

def load(view: str, shot: str, source: Path = folder) -> np.ndarray:
    return np.asarray(Image.open(source / f"{view}-{shot}.png").convert("RGB"), dtype=np.int16)

def moved(a: np.ndarray, b: np.ndarray) -> int:
    """Pixels of a without a similar one in b right there or next to it: more than a line that is rounded to another pixel."""
    best = np.full(a.shape[:2], 255, dtype=np.int16)
    edge = np.pad(b, ((1, 1), (1, 1), (0, 0)), mode="edge")
    for dy in range(3):
        for dx in range(3):
            best = np.minimum(best, np.abs(a - edge[dy:dy + a.shape[0], dx:dx + a.shape[1]]).max(axis=2))
    return int((best > 3 * THRESHOLD).sum())

def compare(view: str) -> str:
    a, b, on = (load(view, s) for s in ("offA", "offB", "on"))
    if other:
        b = load(view, "on", other)
        same = np.abs(b - on).max(axis=2)
        return (f"{view}: {int((same > THRESHOLD).sum()):6d} px differ ({(same > THRESHOLD).mean() * 100:.2f}%), "
                f"{moved(on, b):5d} + {moved(b, on):5d} of them by more than one pixel")
    noise, diff = np.abs(a - b).max(axis=2), np.abs(b - on).max(axis=2)
    bad = diff > THRESHOLD
    if bad.any():
        Image.fromarray((np.clip(diff * 4, 0, 255)).astype(np.uint8)).save(folder / f"diff-{view}.png")
    ys, xs = np.nonzero(bad)
    where = f" x{xs.min()}-{xs.max()} y{ys.min()}-{ys.max()}" if bad.any() else ""
    return (f"{view} old-vs-old: {int((noise > THRESHOLD).sum()):7d} px, max {int(noise.max()):3d} | "
            f"old-vs-new: {int(bad.sum()):7d} px, max {int(diff.max()):3d}, any {int((diff > 0).sum())}{where}")

views = sorted({p.name.split("-")[0] for p in folder.glob("v*-on.png")})
with ThreadPoolExecutor() as pool:
    print("\n".join(pool.map(compare, views)))
