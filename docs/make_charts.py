"""Draws the study's charts from docs/data as SVG, one light and one dark version each. usage: python docs/make_charts.py"""
import csv
from pathlib import Path
from statistics import median
from typing import NamedTuple

DOCS = Path(__file__).resolve().parent
VERSIONS = ("Litematica alone", "1.0", "2.0")
NEWEST = ("Litematica alone", "2.1", "2.2")
LABELS = {"Litematica alone": "Litematica alone", "1.0": "With version 1.0", "2.0": "With version 2.0", "2.1": "With version 2.1",
          "2.2": "With version 2.2"}
FONT = "system-ui, -apple-system, 'Segoe UI', Helvetica, Arial, sans-serif"


class Theme(NamedTuple):
    surface: str
    text: str
    muted: str
    grid: str
    colors: dict[str, str]


THEMES = {
    "light": Theme("#ffffff", "#191919", "#666666", "#e4e4e4", {"2.0": "#257de0", "1.0": "#f47230", "Litematica alone": "#00b894",
                                                                         "2.1": "#f2a600", "2.2": "#257de0"}),
    "dark": Theme("#191919", "#efefef", "#9c9c9c", "#383838", {"2.0": "#338ced", "1.0": "#e76624", "Litematica alone": "#00a888",
                                                                        "2.1": "#d28e05", "2.2": "#338ced"}),
}


def rows(name: str) -> list[dict[str, str]]:
    with open(DOCS / "data" / name, encoding="utf-8") as file:
        return list(csv.DictReader(file))


def text(x: float, y: float, value: str, color: str, size: int = 13, anchor: str = "start", weight: int = 400) -> str:
    return (f'<text x="{x:.1f}" y="{y:.1f}" fill="{color}" font-size="{size}" text-anchor="{anchor}" '
            f'font-weight="{weight}">{value}</text>')


def svg(width: int, height: int, title: str, theme: Theme, body: list[str]) -> str:
    return (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 {width} {height}" width="{width}" height="{height}" '
            f'font-family="{FONT}" role="img" aria-label="{title}"><rect width="{width}" height="{height}" rx="8" '
            f'fill="{theme.surface}"/>' + "".join(body) + "</svg>\n")


def bar(x: float, y: float, width: float, height: float, color: str) -> str:
    r = min(4.0, width / 2)
    return (f'<path d="M{x:.1f} {y:.1f}h{width - r:.1f}a{r} {r} 0 0 1 {r} {r}v{height - 2 * r:.1f}a{r} {r} 0 0 1 -{r} {r}'
            f'h-{width - r:.1f}z" fill="{color}"/>')


def panel(top: int, title: str, note: str, column: str, limit: int, unit: str, theme: Theme, data: str = "speed.csv",
          versions: tuple[str, ...] = VERSIONS) -> list[str]:
    left, plot = 160, 460
    out = [text(24, top, title, theme.text, 15, weight=600), text(24, top + 18, note, theme.muted, 12)]
    for i, version in enumerate(versions):
        value = median(float(r[column]) for r in rows(data) if r["version"] == version)
        y = top + 34 + i * 30
        width = plot * value / limit
        out += [text(left - 12, y + 15, LABELS[version], theme.text, 13, "end"), bar(left, y, width, 20, theme.colors[version]),
                text(left + width + 8, y + 15, f"{value:,.0f} {unit}", theme.text, 13, weight=600)]
    out.append(f'<path d="M{left} {top + 28}v{3 * 30 + 2}" stroke="{theme.grid}" stroke-width="1"/>')
    return out


def speed_chart(theme: Theme) -> str:
    body = panel(34, "Frames per second facing the storage", "Higher is better", "fps_facing_storage", 260, "FPS", theme)
    body += panel(184, "Longest frame after loading the build", "Lower is better", "longest_frame_ms", 3500, "ms", theme)
    return svg(720, 320, "Frames per second and longest frame for Litematica alone, version 1.0 and version 2.0", theme, body)


def newest_chart(theme: Theme) -> str:
    source = {"data": "speed-2.2.csv", "versions": NEWEST}
    body = panel(34, "Frames per second facing the storage", "Higher is better", "fps_facing_storage", 520, "FPS", theme, **source)
    body += panel(184, "Longest frame after loading the build", "Lower is better", "longest_frame_ms", 4500, "ms", theme, **source)
    return svg(720, 320, "Frames per second and longest frame for Litematica alone, version 2.1 and version 2.2", theme, body)


def seconds_chart(theme: Theme) -> str:
    left, right, top, bottom, limit = 52, 580, 96, 300, 400
    data = rows("per-second.csv")

    def px(second: float) -> float:
        return left + (second - 1) * (right - left) / 19

    def py(fps: float) -> float:
        return bottom - (bottom - top) * fps / limit

    out = [text(24, 34, "Frames per second in the 20 seconds after loading", theme.text, 15, weight=600)]
    x = 24.0
    for version in VERSIONS:
        out += [f'<path d="M{x} 56h16" stroke="{theme.colors[version]}" stroke-width="2" stroke-linecap="round"/>',
                text(x + 22, 60, LABELS[version], theme.muted, 12)]
        x += 150
    for fps in range(0, limit + 1, 100):
        out += [f'<path d="M{left} {py(fps):.1f}H{right}" stroke="{theme.grid}" stroke-width="1"/>',
                text(left - 8, py(fps) + 4, str(fps), theme.muted, 12, "end")]
    for second in (1, 5, 10, 15, 20):
        out.append(text(px(second), bottom + 20, str(second), theme.muted, 12, "middle"))
    for first, last, name in ((1, 4, "standing still"), (5, 12, "turning once around"), (13, 20, "facing the storage")):
        out.append(text((px(first) + px(last)) / 2, top - 8, name, theme.muted, 12, "middle"))
    for border in (4.5, 12.5):
        out.append(f'<path d="M{px(border):.1f} {top}V{bottom}" stroke="{theme.grid}" stroke-width="1"/>')
    for version in VERSIONS:
        points = [(s, median(float(r["fps"]) for r in data if r["version"] == version and int(r["second"]) == s)) for s in range(1, 21)]
        path = "L".join(f"{px(s):.1f} {py(v):.1f}" for s, v in points)
        color, (_, latest) = theme.colors[version], points[-1]
        out += [f'<path d="M{path}" fill="none" stroke="{color}" stroke-width="2" stroke-linejoin="round" stroke-linecap="round"/>',
                f'<circle cx="{px(20):.1f}" cy="{py(latest):.1f}" r="4" fill="{color}" stroke="{theme.surface}" stroke-width="2"/>']
        shift = {"1.0": -4, "Litematica alone": 12}.get(version, 4)
        out.append(text(px(20) + 10, py(latest) + shift, f"{LABELS[version]}", theme.text, 12))
    out.append(text((left + right) / 2, bottom + 40, "Seconds after loading", theme.muted, 12, "middle"))
    return svg(720, 356, "Frames per second for each of the 20 seconds after loading a build", theme, out)


def main() -> None:
    for name, theme in THEMES.items():
        (DOCS / "images" / f"speed-{name}.svg").write_text(speed_chart(theme), encoding="utf-8", newline="\n")
        (DOCS / "images" / f"speed-2.2-{name}.svg").write_text(newest_chart(theme), encoding="utf-8", newline="\n")
        (DOCS / "images" / f"seconds-{name}.svg").write_text(seconds_chart(theme), encoding="utf-8", newline="\n")


if __name__ == "__main__":
    main()
