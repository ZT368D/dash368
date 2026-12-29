#!/usr/bin/env python3
# SPDX-License-Identifier: AGPL-3.0-or-later
"""Builds the designs bundled with Dash368 for the Zontes 368's 1024x425 panel.

The design space is 800x416, centred. On 1024x425 the dash shows x = -101..901, so these designs use
negative x and x > 800 to fill the wide panel. Readings that matter stay above y = 326 (284 right of
x = 676), because some Zontes dashes lay their own strip over the bottom.
Run:  python3 build.py   ->  ../app/src/main/assets/dashpacks/*.rsdash
"""
import io, json, pathlib, zipfile
from PIL import Image, ImageDraw

OUT = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/dashpacks"
X0, W, H, K = -112, 1024, 416, 2
NIGHT = dict(top=(16, 21, 27), bot=(6, 8, 11), card=(27, 34, 42), text="#F4F6F8", dim="#93A0AC", acc="#FF9A2E", track="#2C3742", red="#FF4D4D", ground="#0B0E12")
DAY = dict(top=(236, 239, 242), bot=(214, 220, 226), card=(255, 255, 255), text="#12171C", dim="#54616D", acc="#C94F00", track="#C5CDD5", red="#C81E1E", ground="#D6DCE2")


def background(p, cards):
    im = Image.new("RGB", (W * K, H * K))
    d = ImageDraw.Draw(im)
    for y in range(H * K):
        t = y / (H * K - 1)
        d.line([(0, y), (W * K, y)], fill=tuple(round(a + (b - a) * t) for a, b in zip(p["top"], p["bot"])))
    for x, y, w, h in cards:
        d.rounded_rectangle([(x - X0) * K, y * K, (x - X0 + w) * K, (y + h) * K], 12 * K, fill=p["card"])
    b = io.BytesIO()
    im.save(b, "PNG", optimize=True)
    return b.getvalue()


def bg(name): return dict(type="image", src=name, x=X0, y=0, w=W, h=H)
def screen(p, x, y, w, h): return dict(type="screen", x=x, y=y, w=w, h=h, fit="contain", color=p["ground"])
def label(p, x, y, s, size=15, align="center"): return dict(type="text", text=s, x=x, y=y, size=size, font="archivo-semibold", align=align, color=p["dim"])
def value(p, bind, x, y, size, mw, align="center", color=None, font="archivo-extrabold", **k):
    return dict(type="text", bind=bind, x=x, y=y, size=size, font=font, align=align, color=color or p["text"], maxWidth=mw, **k)


def tiles(p, y, h, x, w, items, gap=8):
    """A row of label + value tiles; returns (cards, layers)."""
    tw = (w - gap * (len(items) - 1)) / len(items)
    cards, ls = [], []
    for i, (name, bind, k) in enumerate(items):
        tx = x + i * (tw + gap)
        cards.append((tx, y, tw, h))
        ls.append(label(p, tx + tw / 2, y + 20, name, 14))
        ls.append(value(p, bind, tx + tw / 2, y + h - 11, min(30, h * .5), tw - 14, unitSize=14, **k))
    return cards, ls


KM = dict(decimals=1, unit=" km")
TRIP = ("TRIP", "trip_km", KM)
AVG = ("AVERAGE", "avg_kmh", dict(unit=" km/h"))
TOP = ("TOP SPEED", "max_kmh", dict(unit=" km/h"))
ALT = ("ALTITUDE", "altitude", dict(unit=" m"))
CLOCK = ("TIME", "clock", {})
PHONE = ("PHONE", "phone_battery", dict(unit=" %"))
TURN = ("NEXT TURN", "next_turn_m", dict(unit=" m"))
COOL = ("COOLANT", "coolant", dict(unit=" °C"))
VOLT = ("BATTERY", "volt", dict(decimals=1, unit=" V"))


def tour(p):
    cards, ls = [(610, 10, 282, 140)], [screen(p, -92, 10, 692, 306)]
    ls += [value(p, "speed", 751, 112, 118, 262, font="archivo-black"), label(p, 751, 138, "km/h", 18)]
    for y, h, items in ((158, 58, [TURN]), (224, 58, [CLOCK, PHONE])):
        c, l = tiles(p, y, h, 610, 282, items); cards += c; ls += l
    c, l = tiles(p, 328, 78, -92, 984, [TRIP, AVG, TOP, ALT]); cards += c; ls += l
    ls.append(dict(type="bar", bind="speed", min=0, max=160, scale="speed", x=612, y=295, w=278, h=12, color=p["acc"], track=p["track"], radius=6))
    return cards, ls


def sport(p):
    cx, cy = 40, 142
    ls = [screen(p, 184, 10, 708, 306),
          dict(type="arc", bind="speed", min=0, max=160, scale="speed", cx=cx, cy=cy, r=118, width=16, start=140, sweep=260, color=p["acc"], track=p["track"], cap="round"),
          dict(type="ticks", scale="speed", cx=cx, cy=cy, r=90, start=140, sweep=260, size=15, font="archivo-semibold", color=p["dim"], every=0),
          value(p, "speed", cx, cy + 27, 74, 122, font="archivo-black"), label(p, cx, cy + 50, "km/h", 16)]
    cards, l = tiles(p, 262, 58, -92, 264, [CLOCK, TURN]); ls += l
    c, l = tiles(p, 328, 78, -92, 984, [("RPM", "rpm", {}), COOL, VOLT, TRIP, PHONE]); cards += c; ls += l
    return cards, ls


def twin(p):
    cards, ls = [(-92, 10, 172, 142)], [screen(p, 90, 18, 620, 290)]
    ls += [value(p, "speed", -6, 104, 88, 156, font="archivo-black"), label(p, -6, 132, "km/h", 18)]
    for y, item in ((160, CLOCK), (242, TRIP)):
        c, l = tiles(p, y, 74, -92, 172, [item]); cards += c; ls += l
    for y, item in ((10, TURN), (102, PHONE), (194, AVG)):
        c, l = tiles(p, y, 84, 720, 172, [item]); cards += c; ls += l
    c, l = tiles(p, 328, 78, -92, 984, [TOP, ALT, COOL, VOLT]); cards += c; ls += l
    return cards, ls


def ruler(p):
    """Shows which part of the picture the bike really displays."""
    ls, hair = [], lambda x, y, w, h, c: ls.append(dict(type="bar", bind="clock", min=-2, max=-1, x=x, y=y, w=w, h=h, color=c))
    for y in range(0, 417, 40):
        hair(-101, y, 1002, 1.5, p["track"])
        for x in (-60, 400, 860): ls.append(label(p, x, min(410, y + 20), f"y {y}", 17))
    for x in range(-100, 901, 100):
        hair(x, 0, 1.5, 416, p["track"])
        ls.append(label(p, x + 6, 194, f"x {x}", 15, "left"))
    hair(-101, 325, 1002, 3, p["acc"]); hair(676, 283, 225, 3, p["red"])
    for x, y, w, h in ((-101, 0, 1002, 4), (-101, 412, 1002, 4), (-101, 0, 4, 416), (897, 0, 4, 416)): hair(x, y, w, h, p["acc"])
    ls.append(dict(type="text", text="Photograph this screen", x=630, y=118, size=28, font="archivo-black", align="center", color=p["text"]))
    return [], ls


PACKS = [("dash368-tour", "368 Tour", tour), ("dash368-sport", "368 Sport", sport), ("dash368-twin", "368 Twin", twin), ("dash368-test", "368 Screen test", ruler)]

for pid, name, fn in PACKS:
    m = dict(format=1, id=pid, name=name, author="Dash368", version=1)
    files = {}
    for variant, p in (("night", NIGHT), ("day", DAY)):
        cards, ls = fn(p)
        files[f"bg_{variant}.png"] = background(p, cards)
        m[variant] = dict(layers=[bg(f"bg_{variant}.png")] + ls)
    with zipfile.ZipFile(OUT / f"{pid}.rsdash", "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("dash.json", json.dumps(m, ensure_ascii=False, indent=1))
        for n, b in files.items(): z.writestr(n, b)
    print(pid, (OUT / f"{pid}.rsdash").stat().st_size)
