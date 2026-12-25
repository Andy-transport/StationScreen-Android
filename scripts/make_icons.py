#!/usr/bin/env python3
"""从 artwork/appicon-1024.png 生成 Android 传统图标 + 自适应图标前景。

用法：python3 scripts/make_icons.py
输出：app/src/main/res/mipmap-*/ic_launcher*.png 与 ic_launcher_foreground.png
"""
from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
MASTER = ROOT / "artwork" / "appicon-1024.png"
RES = ROOT / "app" / "src" / "main" / "res"
BG = (11, 13, 16, 255)  # #0B0D10
DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}


def round_mask(size: int) -> Image.Image:
    mask = Image.new("L", (size * 4, size * 4), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, size * 4 - 1, size * 4 - 1], fill=255)
    return mask.resize((size, size), Image.LANCZOS)


def main() -> None:
    master = Image.open(MASTER).convert("RGB")
    assert master.size == (1024, 1024), master.size

    # 1) 自适应图标前景：108dp 画布，图标缩到 72dp（约 66.7%），四周透明。
    fg = Image.new("RGBA", (1024, 1024), (0, 0, 0, 0))
    art = master.resize((684, 684), Image.LANCZOS).convert("RGBA")
    fg.alpha_composite(art, (170, 170))

    for name, px in DENSITIES.items():
        out = RES / f"mipmap-{name}"
        out.mkdir(parents=True, exist_ok=True)

        legacy = master.resize((px, px), Image.LANCZOS)
        legacy.save(out / "ic_launcher.png", "PNG", optimize=True)

        rounded = legacy.convert("RGBA")
        rounded.putalpha(round_mask(px))
        rounded.save(out / "ic_launcher_round.png", "PNG", optimize=True)

        fg_px = round(px * 108 / 48)
        fg.resize((fg_px, fg_px), Image.LANCZOS).save(
            out / "ic_launcher_foreground.png", "PNG", optimize=True
        )
        print(f"mipmap-{name}: legacy {px}px, foreground {fg_px}px")


if __name__ == "__main__":
    main()
