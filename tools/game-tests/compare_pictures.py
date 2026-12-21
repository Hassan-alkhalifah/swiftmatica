"""usage: compare_pictures.py <label>: per view, how much two old-way pictures differ (noise) and how much the new way differs."""
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
from PIL import Image

folder = Path(__file__).resolve().parents[2] / "build/game-tests" / f"pics-{sys.argv[1]}"
THRESHOLD = 8

def load(view: str, shot: str) -> np.ndarray:
    return np.asarray(Image.open(folder / f"{view}-{shot}.png").convert("RGB"), dtype=np.int16)

def compare(view: str) -> str:
    a, b, on = (load(view, s) for s in ("offA", "offB", "on"))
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
