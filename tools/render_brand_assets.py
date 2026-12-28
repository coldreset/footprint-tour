#!/usr/bin/env python3
"""Render the project's README artwork (logo, hero banner and links).

Build-time only. Requires Pillow, NumPy and the Windows fonts referenced in
FONT_CANDIDATES (or set FT_FONT_DIR). Outputs are deterministic PNG files in
docs/assets; the Android build and released APK do not depend on this script.
"""
from __future__ import annotations

import math
import os
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "docs" / "assets"
FONT_DIR = Path(os.environ.get("FT_FONT_DIR", r"C:\Windows\Fonts"))

INK = (6, 47, 43)
MINT = (143, 220, 203)
CREAM = (255, 249, 236)
AMBER = (255, 190, 92)
GOLD = (245, 174, 68)

LANCZOS = Image.Resampling.LANCZOS


def rgb(hex_value: str) -> tuple[int, int, int]:
    h = hex_value.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def font(name: str, size: int) -> ImageFont.FreeTypeFont:
    path = FONT_DIR / name
    if not path.exists():
        fallback = {
            "msyhbd.ttc": "NotoSansSC-VF.ttf",
            "msyh.ttc": "NotoSansSC-VF.ttf",
            "seguisb.ttf": "segoeui.ttf",
            "segoeuib.ttf": "segoeui.ttf",
        }.get(name, "segoeui.ttf")
        path = FONT_DIR / fallback
    return ImageFont.truetype(str(path), size)


def rounded_mask(size: tuple[int, int], radius: float) -> Image.Image:
    mask = Image.new("L", size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, size[0] - 1, size[1] - 1), radius=radius, fill=255)
    return mask


def linear_field(w: int, h: int, start, end, diagonal: float = 0.55) -> np.ndarray:
    """Float RGB field with a diagonal gradient and very light dithering."""
    x = np.arange(w, dtype=np.float32)[None, :] / max(1, w - 1)
    y = np.arange(h, dtype=np.float32)[:, None] / max(1, h - 1)
    t = diagonal * x + (1.0 - diagonal) * y
    a = np.asarray(start, dtype=np.float32)[None, None, :]
    b = np.asarray(end, dtype=np.float32)[None, None, :]
    arr = a + (b - a) * t[..., None]
    rng = np.random.default_rng(20261228)
    arr = arr + rng.uniform(-0.55, 0.55, size=(h, w, 1)).astype(np.float32)
    return arr


def add_glow(arr: np.ndarray, cx: float, cy: float, radius: float, color, strength: float) -> None:
    """Add a soft radial light in place; coordinates are in current pixels."""
    h, w = arr.shape[:2]
    yy, xx = np.ogrid[0:h, 0:w]
    dist = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2).astype(np.float32) / max(1.0, radius)
    f = np.clip(1.0 - dist, 0.0, 1.0)
    f = (f * f * (3.0 - 2.0 * f)) * strength
    col = np.asarray(color, dtype=np.float32)[None, None, :]
    arr += f[..., None] * col


# ---------------------------------------------------------------------------
# Mark / logo
# ---------------------------------------------------------------------------

def pin_mask(side: int, ss: float) -> Image.Image:
    """Union of a circular head and tapered point for the location pin."""
    cx, cy, r = 0.5 * side, 0.360 * side, 0.204 * side
    tip_y = 0.790 * side
    d = tip_y - cy
    cos_a = r / d
    sin_a = math.sqrt(max(0.0, 1.0 - cos_a * cos_a))
    tx, ty = r * sin_a, r * cos_a
    mask = Image.new("L", (side, side), 0)
    dr = ImageDraw.Draw(mask)
    dr.ellipse((cx - r, cy - r, cx + r, cy + r), fill=255)
    dr.polygon([(cx - tx, cy + ty), (cx + tx, cy + ty), (cx, tip_y)], fill=255)
    return mask


def render_logo(size: int) -> Image.Image:
    """Squircle icon: cream pin with an amber destination, on deep teal."""
    q = 3
    n = size * q
    arr = linear_field(n, n, rgb("#20B89A"), rgb("#075C52"), diagonal=0.58)
    add_glow(arr, n * 0.24, n * 0.17, n * 0.83, (105, 234, 201), 0.34)
    add_glow(arr, n * 0.80, n * 0.86, n * 0.62, (0, 43, 41), 0.22)
    arr = np.clip(arr, 0, 255).astype(np.uint8)
    base = Image.fromarray(np.dstack([arr, np.full((n, n), 255, dtype=np.uint8)]), "RGBA")

    # Quiet cartographic rings behind the pin.
    rings = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    rd = ImageDraw.Draw(rings)
    pcx, pcy = n * 0.5, n * 0.37
    for radius, alpha in ((0.295, 26), (0.365, 21), (0.440, 16), (0.520, 11)):
        rr = radius * n
        rd.ellipse((pcx - rr, pcy - rr, pcx + rr, pcy + rr), outline=(214, 255, 242, alpha), width=max(1, round(n * 0.0035)))
    # A few cartographic contour arcs clipped by the squircle.
    for k in range(3):
        pts = []
        rr = n * (0.34 + 0.085 * k)
        for deg in range(-68, 69, 4):
            a = math.radians(deg)
            wob = 1.0 + 0.055 * math.sin(3 * a + k)
            pts.append((pcx + rr * wob * math.cos(a), n * 0.389 + rr * wob * 0.86 * math.sin(a)))
        rd.line(pts, fill=(225, 255, 246, 28), width=max(1, round(n * 0.004)))
    base = Image.alpha_composite(base, rings)

    pin = pin_mask(n, q)
    shadow = Image.new("RGBA", (n, n), (0, 36, 31, 0))
    shadow.putalpha(pin.filter(ImageFilter.GaussianBlur(n * 0.022)).point(lambda v: int(v * 0.34)))
    shadow = Image.composite(shadow, Image.new("RGBA", (n, n), (0, 0, 0, 0)), Image.new("L", (n, n), 255))
    # Offset the blurred shadow without touching the pin itself.
    shifted = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    shifted.alpha_composite(shadow, (round(n * 0.0), round(n * 0.022)))
    base = Image.alpha_composite(base, shifted)

    pin_rgb = linear_field(n, n, rgb("#FFFFFF"), rgb("#E8FAF2"), diagonal=0.0)
    pin_rgba = Image.fromarray(np.dstack([pin_rgb.astype(np.uint8), np.asarray(pin)]), "RGBA")
    base = Image.alpha_composite(base, pin_rgba)

    # Amber destination in the pin's eye, with a soft inner highlight.
    cx, cy, r = n * 0.5, n * 0.360, n * 0.078
    disk = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    dd = ImageDraw.Draw(disk)
    dd.ellipse((cx - r, cy - r, cx + r, cy + r), fill=(247, 166, 58, 255))
    highlight = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    hd = ImageDraw.Draw(highlight)
    hr = r * 0.83
    hd.ellipse((cx - hr, cy - hr - r * 0.06, cx + hr, cy + hr - r * 0.06), fill=(255, 216, 134, 235))
    disk = Image.alpha_composite(disk, highlight)
    # Clip the highlight back to the amber disc.
    amask = Image.new("L", (n, n), 0)
    ImageDraw.Draw(amask).ellipse((cx - r, cy - r, cx + r, cy + r), fill=255)
    disk.putalpha(amask)
    base = Image.alpha_composite(base, disk)

    # Two warm waypoints outside the pin, echoing the app icon.
    dots = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    dr = ImageDraw.Draw(dots)
    for fx, fy, fr, col in ((0.748, 0.238, 0.035, (255, 191, 92, 255)), (0.228, 0.752, 0.023, (255, 216, 151, 255))):
        x, y, rad = fx * n, fy * n, fr * n
        dr.ellipse((x - rad, y - rad, x + rad, y + rad), fill=col)
    base = Image.alpha_composite(base, dots)

    # Soft inner rim keeps the squircle crisp against either GitHub theme.
    rim = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    ImageDraw.Draw(rim).rounded_rectangle((round(n * 0.012), round(n * 0.012), round(n * 0.988), round(n * 0.988)), radius=round(n * 0.228), outline=(230, 255, 248, 48), width=max(1, round(n * 0.008)))
    base = Image.alpha_composite(base, rim)

    mask = rounded_mask((n, n), n * 0.245)
    base.putalpha(mask)
    return base.resize((size, size), LANCZOS)


# ---------------------------------------------------------------------------
# Hero banner
# ---------------------------------------------------------------------------

def bezier(p0, p1, p2, p3, t: float):
    u = 1.0 - t
    return (
        u * u * u * p0[0] + 3 * u * u * t * p1[0] + 3 * u * t * t * p2[0] + t * t * t * p3[0],
        u * u * u * p0[1] + 3 * u * u * t * p1[1] + 3 * u * t * t * p2[1] + t * t * t * p3[1],
    )


def tracked(draw: ImageDraw.ImageDraw, xy, text: str, ft: ImageFont.FreeTypeFont, fill, tracking: float) -> float:
    x, y = xy
    for ch in text:
        draw.text((x, y), ch, font=ft, fill=fill, anchor="ls")
        x += ft.getlength(ch) + tracking
    return x


def route_card(logical_w: int = 460, logical_h: int = 500, scale: int = 6) -> Image.Image:
    """A warm paper route-preview card, rendered at high resolution."""
    w, h = logical_w * scale, logical_h * scale
    s = scale
    arr = linear_field(w, h, rgb("#FFFEF9"), rgb("#F4ECD9"), diagonal=0.42)
    add_glow(arr, w * 0.93, h * 0.04, w * 0.75, (255, 196, 108), 0.19)
    add_glow(arr, w * 0.06, h * 0.90, w * 0.55, (191, 231, 214), 0.19)
    arr = np.clip(arr, 0, 255).astype(np.uint8)
    card = Image.fromarray(np.dstack([arr, np.full((h, w), 255, dtype=np.uint8)]), "RGBA")

    bg = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    bd = ImageDraw.Draw(bg)
    # Cartographic texture: concentric, slightly organic rings on paper.
    cx, cy = w * 0.48, h * 0.405
    for k in range(8):
        rr = w * (0.16 + 0.062 * k)
        pts = []
        for deg in range(0, 361, 4):
            a = math.radians(deg)
            wob = 1.0 + 0.04 * math.sin(3 * a + k * 0.50) + 0.022 * math.cos(5 * a - k * 0.27)
            pts.append((cx + rr * wob * math.cos(a), cy + rr * wob * 0.74 * math.sin(a)))
        bd.line(pts, fill=(19, 116, 100, 15), width=max(1, round(1.25 * s)))
    # Delicate dotted latitude grid, kept behind everything else.
    for gy in range(130, 365, 31):
        for gx in range(52, logical_w - 40, 31):
            rr = 1.15 * s
            bd.ellipse((gx * s - rr, gy * s - rr, gx * s + rr, gy * s + rr), fill=(16, 111, 96, 22))
    card = Image.alpha_composite(card, bg)

    dr = ImageDraw.Draw(card)
    teal = rgb("#0A4A41")
    muted = rgb("#4D7B72")
    amber = rgb("#E5A23C")

    dr.text((36 * s, 29 * s), "路线预览", font=font("msyhbd.ttc", 34 * s), fill=teal, anchor="la")
    dr.text((39 * s, 78 * s), "SIMULATED JOURNEY  /  3 STOPS", font=font("seguisb.ttf", 13 * s), fill=muted, anchor="la")

    # Small paper-luggage tag at the upper right.
    tag = (348 * s, 34 * s, 426 * s, 69 * s)
    dr.rounded_rectangle(tag, radius=17 * s, fill=rgb("#FBE6BD"))
    dr.text((387 * s, 51 * s), "示例", font=font("msyhbd.ttc", 18 * s), fill=rgb("#865710"), anchor="mm")

    # Route: a deliberate S-curve from the lower left to the upper right.
    p0, p1, p2, p3 = (80, 278), (215, 360), (205, 80), (368, 138)
    N = 1200
    samples = [bezier(p0, p1, p2, p3, i / N) for i in range(N + 1)]
    lengths = [0.0]
    for a, b in zip(samples, samples[1:]):
        lengths.append(lengths[-1] + math.hypot(b[0] - a[0], b[1] - a[1]))
    total = lengths[-1]
    spacing = 16.5
    distance = 5.0
    j = 0
    while distance < total - 3:
        while j + 1 < len(lengths) and lengths[j + 1] < distance:
            j += 1
        a = samples[j]
        b = samples[min(j + 1, N)]
        span = max(1e-6, lengths[j + 1] - lengths[j])
        f = (distance - lengths[j]) / span
        x, y = a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f
        rr = 3.25 * s
        dr.ellipse((x * s - rr, y * s - rr, x * s + rr, y * s + rr), fill=(224, 154, 52, 255))
        distance += spacing

    mid = bezier(p0, p1, p2, p3, 0.5)
    stops = [(p0, "01"), (mid, "02")]
    for (px, py), number in stops:
        r = 22.5 * s
        # Tiny soft shadow under each stop.
        sh = Image.new("RGBA", (int(r * 2 + 20 * s), int(r * 2 + 20 * s)), (0, 0, 0, 0))
        sd = ImageDraw.Draw(sh)
        sd.ellipse((10 * s, 12 * s, 10 * s + 2 * r, 12 * s + 2 * r), fill=(4, 48, 42, 68))
        sh = sh.filter(ImageFilter.GaussianBlur(4.5 * s))
        card.alpha_composite(sh, (round(px * s - r - 10 * s), round(py * s - r - 10 * s)))
        dr = ImageDraw.Draw(card)
        dr.ellipse((px * s - r, py * s - r, px * s + r, py * s + r), fill=teal)
        dr.text((px * s, py * s - 0.5 * s), number, font=font("segoeuib.ttf", 17 * s), fill=(255, 249, 235), anchor="mm")

    # Destination marker: warm amber with a cream center.
    px, py = p3
    r = 27 * s
    sh = Image.new("RGBA", (int(r * 2 + 24 * s), int(r * 2 + 24 * s)), (0, 0, 0, 0))
    ImageDraw.Draw(sh).ellipse((12 * s, 15 * s, 12 * s + 2 * r, 15 * s + 2 * r), fill=(128, 83, 14, 86))
    sh = sh.filter(ImageFilter.GaussianBlur(5 * s))
    card.alpha_composite(sh, (round(px * s - r - 12 * s), round(py * s - r - 12 * s)))
    dr = ImageDraw.Draw(card)
    dr.ellipse((px * s - r, py * s - r, px * s + r, py * s + r), fill=rgb("#F2AB45"))
    ir = 8.2 * s
    dr.ellipse((px * s - ir, py * s - ir, px * s + ir, py * s + ir), fill=(255, 252, 242))

    # Stop labels, placed clear of the dotted curve.
    label_font = font("msyhbd.ttc", 27 * s)
    dr.text((80 * s, 311 * s), "上海", font=label_font, fill=teal, anchor="ma")
    dr.text((246 * s, mid[1] * s + 4 * s), "京都", font=label_font, fill=teal, anchor="lm")
    dr.text((368 * s, 174 * s), "悉尼", font=label_font, fill=teal, anchor="ma")

    # Bottom action bar (a visual summary of a dwell setting, not a control).
    bx0, by0, bx1, by1 = 36 * s, 386 * s, 424 * s, 468 * s
    bar = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    barmask = Image.new("L", (w, h), 0)
    ImageDraw.Draw(barmask).rounded_rectangle((bx0, by0, bx1, by1), radius=26 * s, fill=255)
    grad = linear_field(w, h, rgb("#0E7A69"), rgb("#084A41"), diagonal=0.25)
    bar = Image.fromarray(np.dstack([grad.astype(np.uint8), np.full((h, w), 255, dtype=np.uint8)]), "RGBA")
    bar.putalpha(barmask)
    # Shadow under the bar.
    shadow = Image.new("RGBA", (w, h), (4, 48, 43, 0))
    shadow.putalpha(barmask.filter(ImageFilter.GaussianBlur(8 * s)).point(lambda v: int(v * 0.24)))
    card = Image.alpha_composite(card, shadow)
    card = Image.alpha_composite(card, bar)
    dr = ImageDraw.Draw(card)

    # Clock glyph.
    ccx, ccy, cr = 68 * s, 427 * s, 11.5 * s
    dr.ellipse((ccx - cr, ccy - cr, ccx + cr, ccy + cr), outline=(255, 205, 124), width=round(2.5 * s))
    dr.line((ccx, ccy - 6.2 * s, ccx, ccy + 0.8 * s), fill=(255, 224, 160), width=round(2.5 * s))
    dr.line((ccx, ccy + 0.8 * s, ccx + 5.0 * s, ccy + 3.8 * s), fill=(255, 224, 160), width=round(2.5 * s))
    dr.text((93 * s, 425 * s), "每站 20 秒", font=font("msyhbd.ttc", 27 * s), fill=(255, 247, 229), anchor="lm")
    dr.text((333 * s, 425 * s), "出发", font=font("msyhbd.ttc", 26 * s), fill=(255, 209, 126), anchor="lm")
    ax0, ay = 393 * s, 428 * s
    dr.line((ax0, ay, ax0 + 23 * s, ay), fill=(255, 209, 126), width=round(2.8 * s))
    dr.line((ax0 + 15 * s, ay - 7 * s, ax0 + 23 * s, ay, ax0 + 15 * s, ay + 7 * s), fill=(255, 209, 126), width=round(2.8 * s), joint="curve")

    mask = rounded_mask((w, h), 36 * s)
    card.putalpha(mask)
    return card


def render_banner(w: int = 1600, h: int = 720, ss: int = 2) -> Image.Image:
    W, H = w * ss, h * ss
    arr = linear_field(W, H, rgb("#042825"), rgb("#0D6659"), diagonal=0.64)
    add_glow(arr, W * 0.17, H * 0.11, W * 0.46, (27, 155, 133), 0.19)
    add_glow(arr, W * 0.82, H * 0.46, W * 0.28, (24, 143, 126), 0.17)
    add_glow(arr, W * 0.95, H * 0.02, W * 0.26, (238, 165, 69), 0.085)
    add_glow(arr, W * 0.04, H * 1.0, W * 0.30, (0, 33, 30), 0.13)
    arr = np.clip(arr, 0, 255).astype(np.uint8)
    img = Image.fromarray(arr, "RGB").convert("RGBA")
    img.putalpha(rounded_mask((W, H), 46 * ss))

    deco = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    dd = ImageDraw.Draw(deco)
    # Fine dotted survey grid only on the right half.
    for gy in range(36, h, 38):
        for gx in range(1010, w - 20, 38):
            r = 1.15 * ss
            dd.ellipse((gx * ss - r, gy * ss - r, gx * ss + r, gy * ss + r), fill=(180, 238, 223, 23))
    # Topographic contours curling around the ticket.
    cx, cy = 1330, 340
    for i in range(15):
        rr = 88 + i * 29
        pts = []
        shift_x = 15 * math.sin(i * 0.37)
        shift_y = 10 * math.cos(i * 0.31)
        for deg in range(0, 361, 3):
            a = math.radians(deg)
            wob = 1.0 + 0.055 * math.sin(3 * a + i * 0.24) + 0.026 * math.cos(5 * a - i * 0.19)
            pts.append(((cx + shift_x + rr * wob * math.cos(a) * 1.24) * ss, (cy + shift_y + rr * wob * math.sin(a) * 0.84) * ss))
        alpha = 26 if i % 3 == 0 else 17
        dd.line(pts, fill=(162, 230, 214, alpha), width=max(2, round(1.25 * ss)))
    # Sparse coordinate ticks give the illustration a cartographic flavour.
    ticks = [(60, 65), (1540, 65), (60, 655), (1540, 655)]
    for tx, ty in ticks:
        r = 4.0 * ss
        dd.line(((tx - 11) * ss, ty * ss, (tx + 11) * ss, ty * ss), fill=(255, 219, 158, 74), width=round(1.5 * ss))
        dd.line((tx * ss, (ty - 11) * ss, tx * ss, (ty + 11) * ss), fill=(255, 219, 158, 74), width=round(1.5 * ss))
        dd.ellipse((tx * ss - r, ty * ss - r, tx * ss + r, ty * ss + r), outline=(255, 219, 158, 96), width=round(1.6 * ss))
    img = Image.alpha_composite(img, deco)

    # App mark with a small warm/mint halo and a soft drop shadow.
    logo_size = 182 * ss
    logo = render_logo(logo_size)
    lx, ly = 96 * ss, 108 * ss
    layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    layer.alpha_composite(logo, (lx, ly))
    alpha = layer.getchannel("A")
    shadow = Image.new("RGBA", (W, H), (0, 24, 21, 0))
    shadow.putalpha(alpha.filter(ImageFilter.GaussianBlur(15 * ss)).point(lambda v: int(v * 0.58)))
    img = Image.alpha_composite(img, ImageChops_offset(shadow, 0, 12 * ss))
    img = Image.alpha_composite(img, layer)

    dr = ImageDraw.Draw(img)
    x_text = 312 * ss
    # Eyebrow, title and the English wordmark.
    tracked(dr, (x_text + 2 * ss, 134 * ss), "ANDROID  ·  OFFLINE  CITY  ATLAS", font("seguisb.ttf", 20 * ss), (158, 228, 212, 255), 2.65 * ss)
    dr.text((x_text - 3 * ss, 149 * ss), "足迹巡游", font=font("msyhbd.ttc", 117 * ss), fill=(255, 249, 234), anchor="la")
    tracked(dr, (x_text + 4 * ss, 334 * ss), "FOOTPRINT TOUR", font("seguisb.ttf", 31 * ss), (255, 214, 143, 255), 7.4 * ss)

    # A short amber rule introduces the tagline.
    dr.rounded_rectangle((98 * ss, 375 * ss, 152 * ss, 381 * ss), radius=3 * ss, fill=(255, 190, 92))
    dr.text((96 * ss, 398 * ss), "把世界，排成一段可以走的路线。", font=font("msyhbd.ttc", 55 * ss), fill=(255, 249, 235), anchor="la")
    dr.text((99 * ss, 478 * ss), "离线世界城市库   ·   多站自动巡游   ·   可暂停，可还原", font=font("msyh.ttc", 28 * ss), fill=(186, 227, 216), anchor="la")

    # Call-to-action pills inside the banner (the whole banner links to the release).
    pills = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    pd = ImageDraw.Draw(pills)
    b0 = (98 * ss, 559 * ss, 464 * ss, 629 * ss)
    # Soft shadow under the primary pill.
    pshadow = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(pshadow).rounded_rectangle((b0[0], b0[1] + 8 * ss, b0[2], b0[3] + 8 * ss), radius=35 * ss, fill=(0, 28, 25, 112))
    pshadow = pshadow.filter(ImageFilter.GaussianBlur(9 * ss))
    pills = Image.alpha_composite(pills, pshadow)
    pd = ImageDraw.Draw(pills)
    pill_font = font("msyhbd.ttc", 29 * ss)
    pill_text_w = pd.textlength("下载 Android 版", font=pill_font)
    arrow_w, arrow_gap = 22 * ss, 15 * ss
    group_x = b0[0] + (b0[2] - b0[0] - (arrow_w + arrow_gap + pill_text_w)) / 2
    pd.rounded_rectangle(b0, radius=35 * ss, fill=(255, 190, 92, 255))
    # Down-arrow inside the amber pill.
    acx, acy = group_x + arrow_w / 2, 593 * ss
    pd.line((acx, acy - 10 * ss, acx, acy + 10 * ss), fill=(6, 47, 43, 255), width=round(3.1 * ss))
    pd.line((acx - 8 * ss, acy + 2 * ss, acx, acy + 10 * ss, acx + 8 * ss, acy + 2 * ss), fill=(6, 47, 43, 255), width=round(3.1 * ss), joint="curve")
    pd.text((group_x + arrow_w + arrow_gap, 593 * ss), "下载 Android 版", font=pill_font, fill=(6, 47, 43, 255), anchor="lm")
    q0 = (478 * ss, 559 * ss, 866 * ss, 629 * ss)
    pd.rounded_rectangle(q0, radius=35 * ss, fill=(255, 255, 255, 16), outline=(158, 226, 210, 95), width=round(1.7 * ss))
    version_font = font("segoeuib.ttf", 27 * ss)
    android_font = font("segoeuib.ttf", 26 * ss)
    version_w = pd.textlength("v2.2.3", font=version_font)
    android_w = pd.textlength("Android 8.0+", font=android_font)
    dot_gap, dot_d = 21 * ss, 6 * ss
    group_w = version_w + dot_gap + dot_d + dot_gap + android_w
    start_x = q0[0] + (q0[2] - q0[0] - group_w) / 2
    pd.text((start_x, 593 * ss), "v2.2.3", font=version_font, fill=(238, 255, 248, 255), anchor="lm")
    dcx = start_x + version_w + dot_gap + dot_d / 2
    pd.ellipse((dcx - dot_d / 2, 594 * ss - dot_d / 2, dcx + dot_d / 2, 594 * ss + dot_d / 2), fill=(255, 205, 126, 255))
    pd.text((start_x + version_w + dot_gap + dot_d + dot_gap, 593 * ss), "Android 8.0+", font=android_font, fill=(238, 255, 248, 255), anchor="lm")
    img = Image.alpha_composite(img, pills)

    # Warm paper route card on the right, slightly rotated like a ticket on a desk.
    cw, ch = 460, 500
    big = route_card(cw, ch, scale=3)
    big = big.rotate(-4.0, resample=Image.Resampling.BICUBIC, expand=True)
    # Downsample to the banner's supersampled pixel grid.
    target_size = (round(big.width * ss / 3), round(big.height * ss / 3))
    rotated = big.resize(target_size, LANCZOS)
    px = round(1284 * ss - rotated.width / 2)
    py = round(369 * ss - rotated.height / 2)
    clayer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    clayer.alpha_composite(rotated, (px, py))
    cmask = clayer.getchannel("A")
    cshadow = Image.new("RGBA", (W, H), (0, 26, 23, 0))
    cshadow.putalpha(cmask.filter(ImageFilter.GaussianBlur(22 * ss)).point(lambda v: int(v * 0.57)))
    cshadow = ImageChops_offset(cshadow, 0, 19 * ss)
    img = Image.alpha_composite(img, cshadow)
    img = Image.alpha_composite(img, clayer)

    final = img.resize((w, h), LANCZOS)
    final.putalpha(rounded_mask((w, h), 46))
    return final


def ImageChops_offset(img: Image.Image, dx: int, dy: int) -> Image.Image:
    """Translate an RGBA layer on a same-sized transparent canvas."""
    out = Image.new("RGBA", img.size, (0, 0, 0, 0))
    out.alpha_composite(img, (dx, dy))
    return out


# ---------------------------------------------------------------------------
# Small link buttons, exported at 2x for sharp HiDPI display in Markdown.
# ---------------------------------------------------------------------------

def render_button(text: str, icon: str, width: int, theme: str, path: Path) -> None:
    """width is logical CSS width; output is rendered at 2x."""
    q = 6  # internal supersampling
    lw, lh = width, 82
    w, h = lw * q, lh * q
    if theme == "amber":
        a, b = rgb("#FFD282"), rgb("#FFB447")
        text_col = rgb("#062F2B")
        rim = (255, 255, 255, 65)
        gloss = (255, 255, 255, 45)
        sh_col = (0, 0, 0, 75)
    else:
        a, b = rgb("#169783"), rgb("#0A6355")
        text_col = rgb("#FFF9EC")
        rim = (187, 242, 226, 75)
        gloss = (255, 255, 255, 28)
        sh_col = (0, 0, 0, 84)
    arr = linear_field(w, h, a, b, diagonal=0.27)
    add_glow(arr, w * 0.2, 0, w * 0.6, (255, 255, 255), 0.08 if theme == "teal" else 0.10)
    arr = np.clip(arr, 0, 255).astype(np.uint8)
    layer = Image.fromarray(np.dstack([arr, np.full((h, w), 255, dtype=np.uint8)]), "RGBA")
    layer.putalpha(rounded_mask((w, h), 25 * q))
    dr = ImageDraw.Draw(layer)
    dr.rounded_rectangle((q, q, w - q - 1, h - q - 1), radius=24 * q, outline=rim, width=round(1.5 * q))
    # Fine top gloss.
    dr.arc((13 * q, 4 * q, w - 13 * q, h - 10 * q), 200, 340, fill=gloss, width=round(1.4 * q))

    f = font("msyhbd.ttc", 30 * q)
    tw = dr.textlength(text, font=f)
    icon_w = 28 * q
    gap = 15 * q
    start_x = (w - (icon_w + gap + tw)) / 2
    if icon == "download":
        cx, cy = start_x + icon_w * 0.46, h / 2
        lw_ = round(3.4 * q)
        dr.line((cx, cy - 12 * q, cx, cy + 11 * q), fill=text_col, width=lw_)
        dr.line((cx - 8.5 * q, cy + 2.5 * q, cx, cy + 11 * q, cx + 8.5 * q, cy + 2.5 * q), fill=text_col, width=lw_, joint="curve")
        dr.line((cx - 12 * q, cy + 15 * q, cx + 12 * q, cy + 15 * q), fill=text_col, width=round(3.0 * q))
        tx = cx + icon_w * 0.54 + gap + 6 * q
    else:
        # Angle brackets signal source code without resembling a certification seal.
        cx, cy = start_x + icon_w * 0.46, h / 2
        r = 13 * q
        dr.ellipse((cx - r, cy - r, cx + r, cy + r), outline=text_col, width=round(2.7 * q))
        dr.line((cx - 3.0 * q, cy - 6.0 * q, cx - 8.2 * q, cy, cx - 3.0 * q, cy + 6.0 * q), fill=text_col, width=round(2.5 * q), joint="curve")
        dr.line((cx + 3.0 * q, cy - 6.0 * q, cx + 8.2 * q, cy, cx + 3.0 * q, cy + 6.0 * q), fill=text_col, width=round(2.5 * q), joint="curve")
        dr.line((cx + 0.8 * q, cy - 6.5 * q, cx - 0.8 * q, cy + 6.5 * q), fill=text_col, width=round(2.1 * q))
        tx = cx + icon_w * 0.54 + gap + 4 * q
    dr.text((tx, h / 2 - 1.2 * q), text, font=f, fill=text_col, anchor="lm")
    # Drop shadow + halo kept outside the 2x export bounds with a small padding.
    out = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    sh = Image.new("RGBA", (w, h), sh_col)
    sh.putalpha(layer.getchannel("A").filter(ImageFilter.GaussianBlur(6 * q)).point(lambda v: int(v * 0.40)))
    out = Image.alpha_composite(out, sh)
    out = Image.alpha_composite(out, layer)
    out = out.resize((lw * 2, lh * 2), LANCZOS)
    out.save(path, optimize=True)


def render_feature_icon(kind: str, path: Path) -> None:
    """Four small illustrated tiles used as an at-a-glance feature rail."""
    q = 4
    logical = 80
    n = logical * q
    palettes = {
        "atlas": ("#E6F7F0", "#C6EBDE", "#0C7463", "#F3AB44"),
        "route": ("#168875", "#074A40", "#FFF8E8", "#FFC15C"),
        "timer": ("#FFF1D2", "#FFD386", "#09584C", "#E28A1A"),
        "update": ("#DDF3EE", "#BEE3DB", "#0B6A5B", "#F2A93B"),
    }
    a, b, stroke, accent = palettes[kind]
    arr = linear_field(n, n, rgb(a), rgb(b), diagonal=0.55)
    add_glow(arr, n * 0.20, n * 0.12, n * 0.68, (255, 255, 255), 0.18)
    arr = np.clip(arr, 0, 255).astype(np.uint8)
    tile = Image.fromarray(np.dstack([arr, np.full((n, n), 255, dtype=np.uint8)]), "RGBA")
    dr = ImageDraw.Draw(tile)
    P = lambda x, y: (x * q, y * q)
    W = lambda value: max(1, round(value * q))
    col = rgb(stroke)
    warm = rgb(accent)

    if kind == "atlas":
        cx, cy, r = 39.0, 40.0, 21.0
        dr.ellipse(((cx - r) * q, (cy - r) * q, (cx + r) * q, (cy + r) * q), outline=col, width=W(3.0))
        dr.ellipse(((cx - 9.2) * q, (cy - r) * q, (cx + 9.2) * q, (cy + r) * q), outline=col, width=W(2.5))
        for dy in (-8.0, 8.0):
            half = math.sqrt(r * r - dy * dy) - 0.6
            dr.line(((cx - half) * q, (cy + dy) * q, (cx + half) * q, (cy + dy) * q), fill=col, width=W(2.3))
        dr.line(((cx - r + 0.8) * q, cy * q, (cx + r - 0.8) * q, cy * q), fill=col, width=W(2.3))
        # Amber location accent, with a subtle paper-coloured halo.
        px, py = 51.5, 30.5
        dr.ellipse(((px - 7.0) * q, (py - 7.0) * q, (px + 7.0) * q, (py + 7.0) * q), fill=rgb("#E9F8F1"))
        dr.ellipse(((px - 5.4) * q, (py - 5.4) * q, (px + 5.4) * q, (py + 5.4) * q), fill=warm)
    elif kind == "route":
        p0, p1, p2, p3 = (21, 57), (49, 70), (27, 17), (60, 24)
        samples = [bezier(p0, p1, p2, p3, i / 360) for i in range(361)]
        lengths = [0.0]
        for s0, s1 in zip(samples, samples[1:]):
            lengths.append(lengths[-1] + math.hypot(s1[0] - s0[0], s1[1] - s0[1]))
        d, j = 7.4, 0
        while d < lengths[-1] - 1.5:
            while j + 1 < len(lengths) and lengths[j + 1] < d:
                j += 1
            t = (d - lengths[j]) / max(1e-6, lengths[j + 1] - lengths[j])
            x = samples[j][0] + (samples[j + 1][0] - samples[j][0]) * t
            y = samples[j][1] + (samples[j + 1][1] - samples[j][1]) * t
            rr = 2.0 * q
            dr.ellipse((x * q - rr, y * q - rr, x * q + rr, y * q + rr), fill=warm)
            d += 7.2
        # Start point and the amber destination.
        rr = 5.2 * q
        dr.ellipse((p0[0] * q - rr, p0[1] * q - rr, p0[0] * q + rr, p0[1] * q + rr), fill=col)
        rr = 7.0 * q
        dr.ellipse((p3[0] * q - rr, p3[1] * q - rr, p3[0] * q + rr, p3[1] * q + rr), fill=warm)
        rr = 2.8 * q
        dr.ellipse((p3[0] * q - rr, p3[1] * q - rr, p3[0] * q + rr, p3[1] * q + rr), fill=col)
    elif kind == "timer":
        # Stopwatch with a crown, one amber hand and a cream centre.
        dr.rounded_rectangle((34 * q, 15 * q, 46 * q, 22 * q), radius=2.5 * q, fill=col)
        dr.rounded_rectangle((37.0 * q, 21 * q, 43.0 * q, 29 * q), radius=1.8 * q, fill=col)
        cx, cy, r = 40.0, 44.0, 18.0
        dr.ellipse((cx * q - r * q, cy * q - r * q, cx * q + r * q, cy * q + r * q), fill=rgb("#FFF9E8"), outline=col, width=W(3.1))
        # Small side pusher.
        dr.line((55 * q, 29 * q, 59 * q, 33 * q), fill=col, width=W(3.1))
        dr.ellipse((58.4 * q, 25.7 * q, 65.0 * q, 32.3 * q), fill=col)
        # Minute ticks.
        for angle in (0, 90, 180, 270):
            fx = cx + math.cos(math.radians(angle)) * 13.0
            fy = cy + math.sin(math.radians(angle)) * 13.0
            rr = 1.15 * q
            dr.ellipse((fx * q - rr, fy * q - rr, fx * q + rr, fy * q + rr), fill=col)
        dr.line((cx * q, cy * q, cx * q, (cy - 10.0) * q), fill=col, width=W(3.0))
        dr.line((cx * q, cy * q, (cx + 8.0) * q, (cy + 4.2) * q), fill=warm, width=W(3.3))
        dr.ellipse(((cx - 2.4) * q, (cy - 2.4) * q, (cx + 2.4) * q, (cy + 2.4) * q), fill=col)
    elif kind == "update":
        # Two circular arrows: check, fetch, hand a verified build to the system.
        cx, cy, r = 40.0, 40.0, 19.0
        dr.arc(((cx - r) * q, (cy - r) * q, (cx + r) * q, (cy + r) * q), start=202, end=332, fill=col, width=W(3.8))
        dr.arc(((cx - r) * q, (cy - r) * q, (cx + r) * q, (cy + r) * q), start=22, end=152, fill=col, width=W(3.8))
        def arrowhead(phi_deg, direction=1):
            phi = math.radians(phi_deg)
            ex, ey = cx + r * math.cos(phi), cy + r * math.sin(phi)
            # Unit tangent for increasing angle is (-sin, cos).
            tx, ty = -math.sin(phi) * direction, math.cos(phi) * direction
            nx, ny = -ty, tx
            size = 7.3
            half = 4.5
            pts = [P(ex + tx * 2.4, ey + ty * 2.4),
                   P(ex - tx * size * 0.68 + nx * half, ey - ty * size * 0.68 + ny * half),
                   P(ex - tx * size * 0.68 - nx * half, ey - ty * size * 0.68 - ny * half)]
            dr.polygon(pts, fill=col)
        arrowhead(332, 1)
        arrowhead(152, 1)
        # Small warm centre accent.
        rr = 5.3 * q
        dr.ellipse((cx * q - rr, cy * q - rr, cx * q + rr, cy * q + rr), fill=warm)

    rim = Image.new("RGBA", (n, n), (0, 0, 0, 0))
    ImageDraw.Draw(rim).rounded_rectangle((q, q, n - q - 1, n - q - 1), radius=23 * q, outline=(255, 255, 255, 58), width=W(1.15))
    tile = Image.alpha_composite(tile, rim)
    tile.putalpha(rounded_mask((n, n), 23.5 * q))
    tile = tile.resize((160, 160), LANCZOS)
    tile.save(path, optimize=True)


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    render_logo(512).save(OUT / "logo.png", optimize=True)
    render_banner().save(OUT / "banner.png", optimize=True)
    render_button("下载 Android 版", "download", 344, "amber", OUT / "button-download.png")
    render_button("浏览项目源码", "source", 306, "teal", OUT / "button-source.png")
    for kind in ("atlas", "route", "timer", "update"):
        render_feature_icon(kind, OUT / f"icon-{kind}.png")
    for p in sorted(OUT.glob("*.png")):
        with Image.open(p) as im:
            print(f"{p.name}: {im.width}x{im.height}, {p.stat().st_size} bytes")


if __name__ == "__main__":
    main()
