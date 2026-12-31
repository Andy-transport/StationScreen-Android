#!/usr/bin/env python3
"""从 artwork/appicon-1024.png（白底「和谐」红色机车插画）生成 Android 图标资源。

用法：python3 scripts/make_icons.py
输出：
  app/src/main/res/mipmap-*/ic_launcher.png          传统方形图标（白底 #FFFFFF）
  app/src/main/res/mipmap-*/ic_launcher_round.png    传统圆形图标（白底 #FFFFFF）
  app/src/main/res/mipmap-*/ic_launcher_foreground.png  自适应图标前景（透明底，108dp 画布）

自适应图标规范（v1.0.12 起）：
  - 画布 108dp × 108dp，可见安全区为居中直径 66dp 的圆（半径 33dp）。
  - 原图等比缩放、按内容外接框精确居中，内容最远像素到画布中心的半径
    限制在 SAFE_RADIUS_DP = 32.5dp 以内（留 0.5dp 余量），因此受电弓顶部、
    两侧扶手、排障器与车轮底部在圆形 / 水滴 / 圆角矩形遮罩下都不会被裁切。
  - 原图白底在边缘泛洪去除为透明，背景层 @color/ic_launcher_background = #FFFFFF，
    与插画白底无缝融合。
"""
from collections import deque
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
MASTER = ROOT / "artwork" / "appicon-1024.png"
RES = ROOT / "app" / "src" / "main" / "res"

DENSITIES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
ADAPTIVE_SIZE_DP = 108
SAFE_RADIUS_DP = 32.5      # 66dp 安全圆半径 33dp，留 0.5dp 余量
LEGACY_HEIGHT_RATIO = 0.88  # 传统图标内主内容高度约占 88%


def remove_white_background(img: Image.Image) -> Image.Image:
    """从四边泛洪，把与边缘连通的近白底色变为透明（不触及插画内部的白色细节）。"""
    rgb = img.convert("RGB")
    arr = np.asarray(rgb).astype(np.int16)
    mx = arr.max(axis=2)
    mn = arr.min(axis=2)
    near_white = (mn >= 236) & ((mx - mn) <= 16)

    h, w = near_white.shape
    bg = np.zeros((h, w), dtype=bool)
    dq = deque()
    for x in range(w):
        for y in (0, h - 1):
            if near_white[y, x] and not bg[y, x]:
                bg[y, x] = True
                dq.append((y, x))
    for y in range(h):
        for x in (0, w - 1):
            if near_white[y, x] and not bg[y, x]:
                bg[y, x] = True
                dq.append((y, x))
    while dq:
        y, x = dq.popleft()
        for ny, nx in ((y - 1, x), (y + 1, x), (y, x - 1), (y, x + 1)):
            if 0 <= ny < h and 0 <= nx < w and near_white[ny, nx] and not bg[ny, nx]:
                bg[ny, nx] = True
                dq.append((ny, nx))

    rgba = np.asarray(rgb).astype(np.uint8).copy()
    alpha = np.where(bg, 0, 255).astype(np.uint8)
    # 透明区域 RGB 保持近白，缩放时边缘不会产生深色描边
    rgba[bg] = (255, 255, 255)
    return Image.fromarray(np.dstack([rgba, alpha]), "RGBA")


def content_metrics(art: Image.Image):
    """返回内容外接框、中心与最远像素半径（像素单位）。"""
    a = np.asarray(art)[:, :, 3]
    ys, xs = np.where(a > 24)
    x0, x1, y0, y1 = xs.min(), xs.max(), ys.min(), ys.max()
    cx, cy = (x0 + x1) / 2.0, (y0 + y1) / 2.0
    rmax = float(np.sqrt((xs - cx) ** 2 + (ys - cy) ** 2).max()) + 0.71
    return (x0, y0, x1, y1), (cx, cy), rmax


def place_centered(art: Image.Image, canvas_px: int, scale: float, center) -> Image.Image:
    """把 art 以 scale 缩放后，按 center 对齐到透明画布正中。"""
    w, h = art.size
    sw, sh = max(1, round(w * scale)), max(1, round(h * scale))
    scaled = art.resize((sw, sh), Image.LANCZOS)
    canvas = Image.new("RGBA", (canvas_px, canvas_px), (0, 0, 0, 0))
    ox = round(canvas_px / 2.0 - center[0] * scale)
    oy = round(canvas_px / 2.0 - center[1] * scale)
    canvas.alpha_composite(scaled, (ox, oy))
    return canvas


def round_mask(size: int) -> Image.Image:
    mask = Image.new("L", (size * 4, size * 4), 0)
    ImageDraw.Draw(mask).ellipse([0, 0, size * 4 - 1, size * 4 - 1], fill=255)
    return mask.resize((size, size), Image.LANCZOS)


def main() -> None:
    master = Image.open(MASTER).convert("RGB")
    art = remove_white_background(master)
    bbox, center, rmax = content_metrics(art)
    content_h = bbox[3] - bbox[1] + 1
    content_w = bbox[2] - bbox[0] + 1
    print(f"master {master.size}, content bbox {bbox}, center {center}, rmax {rmax:.2f}px")

    # 高清工作画布：自适应 16 px/dp（108dp → 1728px）；传统 24 px/dp（48dp → 1152px）
    HI_ADAPTIVE = ADAPTIVE_SIZE_DP * 16
    scale_adaptive = (SAFE_RADIUS_DP * 16.0) / rmax
    fg_hi = place_centered(art, HI_ADAPTIVE, scale_adaptive, center)
    adaptive_content_h_dp = content_h * scale_adaptive / 16.0
    adaptive_content_w_dp = content_w * scale_adaptive / 16.0
    print(
        f"adaptive: content {adaptive_content_w_dp:.1f} × {adaptive_content_h_dp:.1f} dp "
        f"({adaptive_content_h_dp / ADAPTIVE_SIZE_DP * 100:.1f}% of 108dp), max radius {SAFE_RADIUS_DP}dp / safe 33dp"
    )

    HI_LEGACY = 48 * 24
    scale_legacy = (LEGACY_HEIGHT_RATIO * 48 * 24.0) / content_h
    legacy_hi = Image.new("RGBA", (HI_LEGACY, HI_LEGACY), (255, 255, 255, 255))
    art_placed = place_centered(art, HI_LEGACY, scale_legacy, center)
    legacy_hi.alpha_composite(art_placed)
    legacy_round_hi = legacy_hi.copy()
    legacy_round_hi.putalpha(round_mask(HI_LEGACY))
    legacy_rmax_dp = rmax * scale_legacy / 24.0
    print(f"legacy: content height {LEGACY_HEIGHT_RATIO * 48:.1f}dp, max radius {legacy_rmax_dp:.1f}dp / 24dp")

    for name, px in DENSITIES.items():
        out = RES / f"mipmap-{name}"
        out.mkdir(parents=True, exist_ok=True)

        legacy_hi.convert("RGB").resize((px, px), Image.LANCZOS).save(
            out / "ic_launcher.png", "PNG", optimize=True
        )
        legacy_round_hi.resize((px, px), Image.LANCZOS).save(
            out / "ic_launcher_round.png", "PNG", optimize=True
        )
        fg_px = round(px * 108 / 48)
        fg_hi.resize((fg_px, fg_px), Image.LANCZOS).save(
            out / "ic_launcher_foreground.png", "PNG", optimize=True
        )
        print(f"mipmap-{name}: legacy {px}px, foreground {fg_px}px")


if __name__ == "__main__":
    main()
