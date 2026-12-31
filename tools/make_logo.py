#!/usr/bin/env python3
"""Generate the Zelvi Keyboard logo.

Pure-Python rasteriser (no Pillow needed): a rounded-corner tile with a
teal-to-blue gradient and a keyboard glyph made of rounded keys, one
amber accent key and a wide space bar. Renders a 1024px master with
signed-distance anti-aliasing, then box-downsamples to every launcher
density plus docs/logo.png. The matching adaptive-icon vector lives in
res/drawable/ic_launcher_foreground.xml (same 108-unit layout).
"""

import math
import struct
import zlib
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "app/src/main/res"

MASTER = 1024
TILE_RADIUS = 24.0          # in 108-unit space
GRAD_A = (13, 176, 176)     # top-left teal
GRAD_B = (37, 99, 235)      # bottom-right blue
KEY = (255, 255, 255)
KEY_SOFT = (226, 240, 255)
ACCENT = (251, 191, 36)     # amber

# (x, y, w, h, radius, colour) in 108-unit space
KEYS = []


def add_row(y, count, key_w=11.0, key_h=11.0, gap=3.0, radius=2.6,
            colour=KEY, accent_index=-1):
    total = count * key_w + (count - 1) * gap
    x = (108.0 - total) / 2.0
    for i in range(count):
        c = ACCENT if i == accent_index else colour
        KEYS.append((x, y, key_w, key_h, radius, c))
        x += key_w + gap


add_row(25.0, 7)
add_row(40.0, 7, accent_index=3)
add_row(55.0, 6, colour=KEY_SOFT)
KEYS.append(((108.0 - 44.0) / 2.0, 70.0, 44.0, 9.5, 4.2, KEY))  # space bar


def sdf_rounded(px, py, x, y, w, h, r):
    cx = x + w / 2.0
    cy = y + h / 2.0
    qx = abs(px - cx) - (w / 2.0 - r)
    qy = abs(py - cy) - (h / 2.0 - r)
    ax = qx if qx > 0 else 0.0
    ay = qy if qy > 0 else 0.0
    return math.hypot(ax, ay) + min(max(qx, qy), 0.0) - r


def coverage(dist):
    c = 0.5 - dist
    if c < 0.0:
        return 0.0
    if c > 1.0:
        return 1.0
    return c


def render(size):
    scale = size / 108.0
    pixels = bytearray(size * size * 4)
    for row in range(size):
        py = (row + 0.5) / scale
        v = row / max(1, size - 1)
        for col in range(size):
            px = (col + 0.5) / scale
            u = col / max(1, size - 1)
            t = (u + v) / 2.0
            idx = (row * size + col) * 4
            tile_d = sdf_rounded(px, py, 0.0, 0.0, 108.0, 108.0, TILE_RADIUS)
            tile_a = coverage(tile_d * scale)
            if tile_a <= 0.0:
                continue
            r = GRAD_A[0] + (GRAD_B[0] - GRAD_A[0]) * t
            g = GRAD_A[1] + (GRAD_B[1] - GRAD_A[1]) * t
            b = GRAD_A[2] + (GRAD_B[2] - GRAD_A[2]) * t
            # subtle top highlight
            hi = max(0.0, 1.0 - py / 60.0) * 0.10
            r += (255 - r) * hi
            g += (255 - g) * hi
            b += (255 - b) * hi
            for (x, y, w, h, rad, colour) in KEYS:
                if px < x - 2 or px > x + w + 2 or py < y - 2 or py > y + h + 2:
                    continue
                d = sdf_rounded(px, py, x, y, w, h, rad)
                a = coverage(d * scale)
                if a > 0:
                    r += (colour[0] - r) * a
                    g += (colour[1] - g) * a
                    b += (colour[2] - b) * a
            pixels[idx] = int(r)
            pixels[idx + 1] = int(g)
            pixels[idx + 2] = int(b)
            pixels[idx + 3] = int(tile_a * 255)
    return pixels


def downsample(src, src_size, dst_size):
    """Area-average downsample (src is square RGBA bytes)."""
    if src_size == dst_size:
        return bytes(src)
    out = bytearray(dst_size * dst_size * 4)
    ratio = src_size / dst_size
    for row in range(dst_size):
        y0 = row * ratio
        y1 = y0 + ratio
        sy0 = int(math.floor(y0))
        sy1 = min(src_size, int(math.ceil(y1)))
        for col in range(dst_size):
            x0 = col * ratio
            x1 = x0 + ratio
            sx0 = int(math.floor(x0))
            sx1 = min(src_size, int(math.ceil(x1)))
            sr = sg = sb = sa = wsum = 0.0
            for sy in range(sy0, sy1):
                wy = min(y1, sy + 1) - max(y0, sy)
                if wy <= 0:
                    continue
                base = sy * src_size * 4
                for sx in range(sx0, sx1):
                    wx = min(x1, sx + 1) - max(x0, sx)
                    if wx <= 0:
                        continue
                    w = wx * wy
                    i = base + sx * 4
                    sr += src[i] * w
                    sg += src[i + 1] * w
                    sb += src[i + 2] * w
                    sa += src[i + 3] * w
                    wsum += w
            idx = (row * dst_size + col) * 4
            if sa > 0 and wsum > 0:
                # un-premultiply-ish: keep hue, scale alpha coverage
                out[idx] = int(sr / wsum)
                out[idx + 1] = int(sg / wsum)
                out[idx + 2] = int(sb / wsum)
                out[idx + 3] = int(sa / wsum)
    return bytes(out)


def write_png(path, rgba, size):
    def chunk(tag, data):
        c = struct.pack(">I", len(data)) + tag + data
        return c + struct.pack(">I", zlib.crc32(tag + data) & 0xFFFFFFFF)

    raw = bytearray()
    stride = size * 4
    for row in range(size):
        raw.append(0)
        raw.extend(rgba[row * stride:(row + 1) * stride])
    png = b"\x89PNG\r\n\x1a\n"
    png += chunk(b"IHDR", struct.pack(">IIBBBBB", size, size, 8, 6, 0, 0, 0))
    png += chunk(b"IDAT", zlib.compress(bytes(raw), 9))
    png += chunk(b"IEND", b"")
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(png)
    print(f"wrote {path} ({size}x{size}, {len(png)} bytes)")


def main():
    master = render(MASTER)
    densities = {
        "mipmap-mdpi": 48,
        "mipmap-hdpi": 72,
        "mipmap-xhdpi": 96,
        "mipmap-xxhdpi": 144,
        "mipmap-xxxhdpi": 192,
    }
    for name, size in densities.items():
        rgba = downsample(master, MASTER, size)
        write_png(RES / name / "ic_launcher.png", rgba, size)
    docs = downsample(master, MASTER, 512)
    write_png(ROOT / "docs/logo.png", docs, 512)
    # Keep a copy of the master for future tweaks (ignored by git? no:
    # store next to the script so designers can re-export).
    write_png(ROOT / "docs/logo-master-1024.png", master, MASTER)


if __name__ == "__main__":
    main()
