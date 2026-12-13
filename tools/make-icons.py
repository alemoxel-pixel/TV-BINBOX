#!/usr/bin/env python3
"""Builds the Android TV icon set from art/icon-source.png (the artwork made by Mike).

    python3 tools/make-icons.py

Outputs:
  app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png  adaptive foreground (432 px, artwork inside the safe zone)
  app/src/main/res/drawable-nodpi/tv_banner.png                 leanback banner 320x180 (centre 16:9 slice of the artwork)
  prints the background colour for res/values/colors.xml
"""
import os
import sys
from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "art", "icon-source.png")
FG = os.path.join(ROOT, "app/src/main/res/mipmap-xxxhdpi/ic_launcher_foreground.png")
BANNER = os.path.join(ROOT, "app/src/main/res/drawable-nodpi/tv_banner.png")

im = Image.open(SRC).convert("RGBA")
bbox = im.convert("L").point(lambda v: 255 if v > 18 else 0).getbbox()
sq = im.crop(bbox)
w, h = sq.size
side = min(w, h)
sq = sq.crop(((w - side) // 2, (h - side) // 2, (w - side) // 2 + side, (h - side) // 2 + side))

# Banner: centre 16:9 band of the square, so the gradient stays intact.
band = int(side * 9 / 16)
y0 = (side - band) // 2
banner = sq.crop((0, y0, side, y0 + band)).resize((320, 180), Image.LANCZOS)
os.makedirs(os.path.dirname(BANNER), exist_ok=True)
banner.save(BANNER)

# Adaptive foreground: rounded corners, scaled into the 66/108 safe zone on a transparent canvas.
mask = Image.new("L", (side, side), 0)
ImageDraw.Draw(mask).rounded_rectangle((0, 0, side - 1, side - 1), radius=int(side * 0.21), fill=255)
sq.putalpha(mask)
canvas = 432
inner = int(canvas * 0.64)
art = sq.resize((inner, inner), Image.LANCZOS)
fg = Image.new("RGBA", (canvas, canvas), (0, 0, 0, 0))
fg.paste(art, ((canvas - inner) // 2, (canvas - inner) // 2), art)
os.makedirs(os.path.dirname(FG), exist_ok=True)
fg.save(FG)

patch = im.crop(bbox).convert("RGB").crop((int(side * 0.10), int(side * 0.10), int(side * 0.14), int(side * 0.14)))
r, g, b = patch.resize((1, 1)).getpixel((0, 0))
print(f"ic_launcher_background = #{r:02x}{g:02x}{b:02x}")
