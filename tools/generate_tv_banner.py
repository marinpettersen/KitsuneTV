#!/usr/bin/env python3
"""Render banner launcher Android TV (tv_banner.png, 640x360 dan 320x180).

Launcher TV menampilkan banner ini sekecil 160x90dp, jadi tulisannya dibuat
tebal dan selebar area aman. Geometri rubah sama dengan simbol icon-brand-mark
di frontend/index.html.

Pakai: python3 tools/generate_tv_banner.py [path/ke/Inter-ExtraBold.otf]
"""

import sys
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
TV_RES = ROOT / "android" / "app" / "src" / "tv" / "res"
DEFAULT_FONT = "/usr/share/fonts/opentype/inter/Inter-ExtraBold.otf"

# Lebih terang dari GRAPHITE supaya tepi kartu terlihat di dok launcher yang gelap.
BACKGROUND = "#3A3A42"
GRAPHITE = "#17171A"
CREAM = "#F2F0EC"
AMBER = "#E8A25C"
AMBER_DARK = "#B87A3E"

FOX = [
    (AMBER, [(34, 30), (46, 42), (62, 42), (74, 30), (78, 56), (54, 82), (30, 56)]),
    (AMBER_DARK, [(36, 35), (44, 43), (38, 47)]),
    (AMBER_DARK, [(72, 35), (64, 43), (70, 47)]),
    (CREAM, [(30, 56), (44, 60), (54, 70), (64, 60), (78, 56), (54, 82)]),
    (GRAPHITE, [(40, 54), (48, 57), (42, 59)]),
    (GRAPHITE, [(68, 54), (60, 57), (66, 59)]),
    (GRAPHITE, [(50, 77), (58, 77), (54, 82)]),
]

WIDTH, HEIGHT = 640, 360
SUPERSAMPLE = 4
FOX_HEIGHT = 168
FOX_TOP = 44
TEXT_WIDTH = 540
TEXT_BASELINE = 312


def render_banner(font_path):
    s = SUPERSAMPLE
    banner = Image.new("RGB", (WIDTH * s, HEIGHT * s), BACKGROUND)
    draw = ImageDraw.Draw(banner)

    k = FOX_HEIGHT * s / 52
    for color, points in FOX:
        draw.polygon(
            [(WIDTH * s / 2 + (x - 54) * k, FOX_TOP * s + (y - 30) * k) for x, y in points],
            fill=color,
        )

    probe = ImageFont.truetype(font_path, 1000)
    font = ImageFont.truetype(font_path, 1000 * TEXT_WIDTH * s / probe.getlength("KitsuneTV"))
    x = (WIDTH - TEXT_WIDTH) / 2 * s
    y = TEXT_BASELINE * s
    draw.text((x, y), "Kitsune", font=font, fill=CREAM, anchor="ls")
    draw.text((x + font.getlength("Kitsune"), y), "TV", font=font, fill=AMBER, anchor="ls")
    return banner


def main():
    banner = render_banner(sys.argv[1] if len(sys.argv) > 1 else DEFAULT_FONT)
    for folder, size in (("drawable-xhdpi", (640, 360)), ("drawable", (320, 180))):
        path = TV_RES / folder / "tv_banner.png"
        banner.resize(size, Image.Resampling.LANCZOS).save(path, optimize=True)
        print(f"{path.relative_to(ROOT)} {size[0]}x{size[1]}")


if __name__ == "__main__":
    main()
