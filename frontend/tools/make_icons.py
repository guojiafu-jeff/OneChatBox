"""Draw every icon and little scene of the chat page and write them into ../web/icons.js.

    python make_icons.py                 # rewrites ../web/icons.js
    python make_icons.py --sheet x.html  # also writes a contact sheet to look at

The pen is doodle.py, so every drawing on the page comes from one hand.  Every drawing
is an <svg> string at its final pixel size.
Drawings that move while something is running are drawn three times with a different
shake; the page flips through the three (the "boiling line" of hand-drawn animation).
"""
import json
import math
import os
import sys

from doodle import INK, PAPER, RED, TAN, Pen

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, '..', 'web', 'icons.js')
CREAM = '#FCFAF5'


# ------------------------------------------------------------------ small icons
def logo(seed=11):
    p = Pen(seed=seed, sw=2.5)
    p.bubble(3, 3, 36, 26, tail=(9, 40), sw=2.5)
    for x in (14, 21, 28):
        p.dot(x, 16, 1.9)
    p.coin(40, 31, 10, sw=2.4)
    return p.svg(54, 44)


def m_text(seed=12):
    p = Pen(seed=seed, sw=2.2)
    p.text(14, 19, 'Aa', size=20)
    return p.svg(28, 24)


def m_image(seed=13):
    p = Pen(seed=seed, sw=2.2, jit=0.5)
    p.rect(3, 3, 22, 18)
    p.poly([(5, 19), (11, 11), (15, 15), (19, 9), (23, 19)], jit=0.25, sw=1.9)
    p.circle(9.5, 7.6, 1.9, sw=1.7, jit=0.2)
    return p.svg(28, 24)


def m_video(seed=14):
    p = Pen(seed=seed, sw=2.2, jit=0.5)
    p.rrect(3, 3, 22, 18, r=5)
    p.poly([(11.5, 7.6), (11.5, 16.4), (18.2, 12)], closed=True, jit=0.2, fill=INK, sw=1.6)
    return p.svg(28, 24)


def cup(size, seed):
    """One paper cup; size 0, 1, 2 = small, medium, large (the three tiers)."""
    p = Pen(seed=seed, sw=2.0, jit=0.4)
    w, h = ((11, 12), (14, 17), (17, 22))[size]
    cx, bot = 12, 27
    top = bot - h
    p.poly([(cx - w / 2, top), (cx + w / 2, top), (cx + w * 0.36, bot), (cx - w * 0.36, bot)], closed=True, jit=0.3)
    p.rrect(cx - w / 2 - 2, top - 4, w + 4, 4.6, r=2, fill=PAPER, sw=1.8)
    if size == 2:
        p.curve([(9.5, 1.2), (11, -1), (9.5, -3.2)], sw=1.5, jit=0.15)
        p.curve([(14.5, 1.2), (16, -1), (14.5, -3.2)], sw=1.5, jit=0.15)
    return p.svg(24, 30)


def wallet(seed=15):
    p = Pen(seed=seed, sw=2.2, jit=0.5)
    p.wallet(3, 3, 30, 21, sw=2.2)
    return p.svg(38, 28)


def coin_plus(seed=16):
    p = Pen(seed=seed, sw=2.1, jit=0.4)
    p.coin(11, 15, 9, sw=2.1)
    p.line((21, 2.5), (21, 10.5), jit=0.15, sw=2.1)
    p.line((17, 6.5), (25, 6.5), jit=0.15, sw=2.1)
    return p.svg(28, 27)


def receipt(seed=17):
    p = Pen(seed=seed, sw=2.0, jit=0.4)
    pts = [(4, 3), (20, 3), (20, 24)]
    for i, x in enumerate((17.3, 14.6, 12, 9.3, 6.6)):
        pts.append((x, 21.4 if i % 2 == 0 else 24))
    pts.append((4, 21.6))
    p.poly(pts, closed=True, jit=0.25)
    for y, x1 in ((8, 16), (12, 13.5), (16, 16)):
        p.line((7.5, y), (x1, y), jit=0.15, sw=1.7)
    return p.svg(24, 28)


def sliders(seed=18):
    p = Pen(seed=seed, sw=2.0, jit=0.4)
    for y, kx in ((6, 17), (13, 8.5), (20, 14)):
        p.line((3, y), (23, y), jit=0.3)
        p.circle(kx, y, 2.9, fill=PAPER, sw=1.9, jit=0.2)
    return p.svg(26, 26)


def close(seed=19):
    p = Pen(seed=seed, sw=2.3, jit=0.4)
    p.line((4, 4), (16, 16))
    p.line((16, 4), (4, 16))
    return p.svg(20, 20)


def plus(seed=20):
    p = Pen(seed=seed, sw=2.2, jit=0.3)
    p.line((8, 2.5), (8, 13.5), jit=0.2)
    p.line((2.5, 8), (13.5, 8), jit=0.2)
    return p.svg(16, 16)


def minus(seed=21):
    p = Pen(seed=seed, sw=2.2, jit=0.3)
    p.line((2.5, 8), (13.5, 8), jit=0.2)
    return p.svg(16, 16)


def check(seed=22, color=None):
    p = Pen(seed=seed, sw=2.4, jit=0.3, ink=color or INK)
    p.poly([(3, 10), (8, 15), (17, 4)], jit=0.25)
    return p.svg(20, 18)


def send(seed=23):
    """A paper plane, drawn in the paper colour because it sits on the dark button."""
    p = Pen(seed=seed, sw=2.2, jit=0.4, ink=CREAM)
    p.poly([(3.5, 13.5), (25, 3.5), (17.5, 25), (13, 16.5)], closed=True, jit=0.3)
    p.line((13, 16.5), (25, 3.5), jit=0.2, sw=1.9)
    return p.svg(28, 28)


def avatar(seed=24):
    p = Pen(seed=seed, sw=2.2, jit=0.5)
    p.person(18, 31, s=0.78, face='smile', body=0)
    return p.svg(36, 34)


def robot(seed=25):
    """A cardboard robot: the stand-in that answers when no real model is called."""
    p = Pen(seed=seed, sw=2.0, jit=0.4)
    p.rect(6, 9, 20, 15)
    p.dot(12.5, 15, 1.6)
    p.dot(19.5, 15, 1.6)
    p.line((12.5, 20), (19.5, 20), jit=0.15, sw=1.7)
    p.line((16, 9), (16, 4), jit=0.15, sw=1.7)
    p.dot(16, 3.2, 1.7)
    p.line((3, 14), (6, 16), jit=0.1, sw=1.7)
    p.line((29, 14), (26, 16), jit=0.1, sw=1.7)
    return p.svg(32, 27)


def underline(seed=26):
    p = Pen(seed=seed, sw=2.3, jit=0.5)
    p.curve([(2, 5), (16, 3.4), (30, 5.6), (44, 3.6), (58, 5)], jit=0.5)
    return p.svg(60, 9)


def divider(seed=27):
    """A long pen line; the page stretches it across the window."""
    p = Pen(seed=seed, sw=1.6, jit=0.6, ink='#C9BCA6')
    pts = [(0, 4)] + [(x, 4) for x in range(60, 1200, 60)] + [(1200, 4)]
    p.curve(pts, jit=0.7)
    return p.svg(1200, 8).replace('<svg ', '<svg preserveAspectRatio="none" ', 1)


def arrow_hint(seed=28):
    """Points up and to the right, at the top-up button."""
    p = Pen(seed=seed, sw=2.3, jit=0.5, ink=TAN)
    p.arrow([(8, 62), (40, 60), (74, 40), (92, 10)], head=9)
    return p.svg(104, 70)


# ------------------------------------------------------------------ scenes
def hero(seed=11):
    """The figure of the welcome screen: one chat box, one wallet."""
    p = Pen(seed=seed)
    p.bubble(150, 18, 196, 92, tail=(150, 150))
    p.text(186, 76, 'Aa', size=30)
    p.rect(226, 46, 42, 36)
    p.poly([(230, 78), (241, 62), (249, 71), (256, 60), (265, 78)], jit=0.3, sw=2.4)
    p.circle(237, 55, 3.4, sw=2.2)
    p.rrect(284, 46, 44, 36, r=7)
    p.poly([(300, 55), (300, 73), (315, 64)], closed=True, jit=0.3, fill=INK)
    p.wallet(6, 244, 62, 42)
    p.person(120, 196, s=1.5, face='smile', look=0.5, arm_l=(-37, 16, -5), arm_r=(36, -26, 6))
    p.sparkle(352, 132, 6, sw=2.2)
    p.sparkle(48, 150, 5, sw=2.2)
    p.sparkle(332, 158, 3.5, sw=2)
    return p.svg(370, 300)


def thinking(seed):
    p = Pen(seed=seed, sw=2.4, jit=0.6)
    p.bubble(5, 4, 56, 30, tail=(13, 46), sw=2.4)
    for x in (22, 33, 44):
        p.dot(x + p.j(0.5), 19 + p.j(0.7), 2.5)
    return p.svg(68, 50)


def painting(seed):
    """Someone at an easel: a picture is being made."""
    p = Pen(seed=seed, sw=2.6, jit=0.7)
    # easel and canvas
    p.line((116, 66), (102, 124), sw=2.3)
    p.line((152, 66), (166, 124), sw=2.3)
    p.line((134, 66), (134, 118), sw=2.3)
    p.rect(98, 10, 72, 56, fill=PAPER)
    p.poly([(104, 60), (120, 38), (131, 50), (142, 32), (150, 44)], jit=0.4, sw=2.2)
    p.circle(113, 24, 5, sw=2.0, jit=0.3)
    # the painter
    hands, _ = p.person(48, 68, s=0.92, face='smile', look=0.7, arm_r=(34, -14, 5))
    hx, hy = hands[0]
    p.line((hx, hy), (hx + 17, hy - 9), jit=0.2, sw=2.2)
    p.dot(hx + 19, hy - 10, 2.6)
    return p.svg(176, 130)


def filming(seed):
    """Someone cranks an old film camera: a video is being made."""
    p = Pen(seed=seed, sw=2.6, jit=0.7)
    # tripod, camera body, two reels, lens
    for x in (112, 132, 152):
        p.line((132, 84), (x, 128), sw=2.3)
    p.rrect(104, 46, 56, 38, r=6, fill=PAPER)
    for cx in (118, 146):
        p.circle(cx, 30, 14, fill=PAPER, sw=2.4)
        p.dot(cx, 30, 2.4)
        a0 = p.rng.uniform(0, math.pi)
        for k in range(3):
            a = a0 + k * 2 * math.pi / 3
            p.dot(cx + 7.5 * math.cos(a), 30 + 7.5 * math.sin(a), 1.7)
    p.poly([(160, 56), (178, 48), (178, 82), (160, 74)], closed=True, jit=0.3, fill=PAPER)
    for (x0, y0, x1, y1) in ((184, 56, 192, 52), (185, 65, 194, 65), (184, 74, 192, 78)):
        p.line((x0, y0), (x1, y1), jit=0.2, sw=2.0)
    # the crank and the person who turns it
    hands, _ = p.person(46, 66, s=0.92, face='grin', look=0.7, arm_r=(40, 2, 5))
    hx, hy = hands[0]
    p.line((hx, hy), (104, 66), jit=0.2, sw=2.2)
    return p.svg(198, 134)


def quote(seed=31):
    """The app asks before something expensive."""
    p = Pen(seed=seed, sw=2.7)
    p.bubble(78, 4, 66, 40, tail=(74, 56), sw=2.5)
    p.text(111, 31, 'OK ?', size=18)
    hands, _ = p.person(52, 84, s=1.0, face='smile', look=0.5, arm_r=(32, -2, 5))
    hx, hy = hands[0]
    p.line((hx + 1, hy), (hx + 3, hy + 13), jit=0.2, sw=2.0)
    p.poly([(hx - 10, hy + 20), (hx + 3, hy + 12), (hx + 16, hy + 20), (hx + 16, hy + 46), (hx - 10, hy + 46)],
           closed=True, jit=0.3, fill=PAPER, sw=2.4)
    p.circle(hx + 3, hy + 19, 1.8, sw=1.6, jit=0.15)
    p.text(hx + 3, hy + 40, '$', size=17)
    return p.svg(150, 150)


def stop(seed=32):
    """The spending limit: a figure holding up a stop sign."""
    p = Pen(seed=seed, sw=2.7)
    hands, _ = p.person(56, 88, s=1.0, face='flat', arm_r=(24, -34, 6))
    sx, sy = hands[0][0] + 8, hands[0][1] - 27
    pts = [(sx + 24 * math.cos(math.radians(22.5 + 45 * k)), sy + 24 * math.sin(math.radians(22.5 + 45 * k))) for k in range(8)]
    p.poly(pts, closed=True, jit=0.3, stroke=RED, fill=PAPER, sw=2.8)
    p.text(sx, sy + 5, 'STOP', size=13, color=RED)
    return p.svg(150, 152)


def broke(seed=33):
    """An empty wallet, held upside down: nothing falls out but a moth."""
    p = Pen(seed=seed, sw=2.7)
    hands, _ = p.person(54, 84, s=1.0, face='sad', look=0.4, arm_r=(34, -20, 6))
    hx, hy = hands[0]
    p.raw(f'<g transform="rotate(172 {hx + 14:.1f} {hy + 6:.1f})">')
    p.wallet(hx - 12, hy - 14, 52, 36, sw=2.5)
    p.raw('</g>')
    for (dx, dy, ln) in ((2, 34, 9), (16, 40, 7), (30, 33, 8)):
        p.line((hx + dx, hy + dy), (hx + dx - 1, hy + dy + ln), jit=0.2, sw=2.0)
    mx, my = hx + 34, hy + 62                                  # the moth
    p.dot(mx, my, 2.2)
    p.curve([(mx, my), (mx - 8, my - 9), (mx - 11, my - 1), (mx, my)], jit=0.2, sw=1.9)
    p.curve([(mx, my), (mx + 8, my - 9), (mx + 11, my - 1), (mx, my)], jit=0.2, sw=1.9)
    p.curve([(mx - 16, my + 12), (mx - 9, my + 8), (mx - 3, my + 12)], jit=0.2, sw=1.6, dash='1 5')
    return p.svg(160, 152)


def asleep(seed=34):
    """The provider is down: we let it sleep."""
    p = Pen(seed=seed, sw=2.7)
    p.person(54, 84, s=1.0, face='sleep', lean=-1.5)
    p.zzz(80, 46)
    # a socket on the wall and the plug that fell out
    p.rrect(124, 46, 34, 34, r=7, fill=PAPER, sw=2.4)
    p.line((136, 57), (136, 65), sw=2.6, jit=0.1)
    p.line((146, 57), (146, 65), sw=2.6, jit=0.1)
    p.rrect(112, 116, 24, 17, r=5, fill=PAPER, sw=2.3)
    p.line((136, 121), (144, 121), sw=2.4, jit=0.1)
    p.line((136, 128), (144, 128), sw=2.4, jit=0.1)
    p.curve([(112, 124), (98, 122), (92, 134), (78, 136)], jit=0.4, sw=2.3)
    return p.svg(170, 148)


def refused(seed=35):
    """The provider said no to the content."""
    p = Pen(seed=seed, sw=2.7)
    p.bubble(4, 4, 66, 38, tail=(66, 54), sw=2.5)
    p.text(37, 30, 'nope.', size=18)
    hands, _ = p.person(92, 88, s=1.0, face='flat', look=-0.5, arm_l=(-36, -16, -4))
    hx, hy = hands[0]
    for (dx, dy) in ((-13, -9), (-15, 1), (-12, 11)):
        p.line((hx + dx * 0.55, hy + dy * 0.55), (hx + dx, hy + dy), jit=0.15, sw=2.0)
    return p.svg(150, 152)


def shrug(seed=36):
    """No model for this choice."""
    p = Pen(seed=seed, sw=2.7)
    p.bubble(84, 4, 78, 38, tail=(80, 58), sw=2.5)
    p.text(123, 30, 'which one?', size=15)
    p.person(56, 88, s=1.0, face='flat', look=0.3, arm_l=(-26, -8, -8), arm_r=(26, -8, 8))
    return p.svg(170, 152)


def oops(seed=37):
    """Something went wrong between the page and the server."""
    p = Pen(seed=seed, sw=2.7)
    p.bubble(104, 4, 104, 42, tail=(98, 54), sw=2.5)
    p.text(156, 31, 'please work...', size=15)
    _, (hx, hy) = p.person(74, 82, s=1.05, face='wavy')
    p.drop(hx - 28, hy - 6, 1.0, sw=2.1)
    p.drop(hx - 35, hy + 9, 0.8, sw=2.1)
    p.rrect(32, 104, 86, 52, r=6, fill=PAPER)
    p.circle(75, 130, 5.5, sw=2.1)
    p.poly([(18, 158), (132, 158), (139, 169), (11, 169)], closed=True, jit=0.4, fill=PAPER)
    return p.svg(214, 176)


def pretend_image(seed=38):
    """A simulated picture: someone holding up an empty frame."""
    p = Pen(seed=seed, sw=2.7)
    p.person(110, 96, s=1.0, face='grin', arm_l=(-36, 4, -4), arm_r=(36, 4, 4), hold=False)
    p.rect(56, 20, 108, 98, sw=3.0)
    p.rect(64, 28, 92, 82, sw=1.8)
    for (x, y) in ((60, 117), (160, 117)):
        p.dot(x, y, 4.2)
    p.sparkle(34, 40, 5, sw=2.0)
    p.sparkle(188, 60, 4, sw=2.0)
    return p.svg(220, 164)


def pretend_video(seed=39):
    """A simulated video: the same frame, and this time they wave."""
    p = Pen(seed=seed, sw=2.7)
    hands, _ = p.person(110, 96, s=1.0, face='happy', arm_l=(-36, 4, -4), arm_r=(30, -34, 7), hold=False)
    p.rrect(56, 20, 108, 98, r=12, sw=3.0)
    p.dot(60, 117, 4.2)
    hx, hy = hands[1]
    p.dot(hx, hy, 4.2)
    p.curve([(hx + 10, hy - 11), (hx + 15, hy - 2), (hx + 11, hy + 8)], sw=2.0, jit=0.2)
    p.curve([(hx + 19, hy - 15), (hx + 26, hy - 2), (hx + 20, hy + 12)], sw=2.0, jit=0.2)
    p.poly([(68, 96), (68, 110), (80, 103)], closed=True, jit=0.2, fill=INK, sw=1.6)
    return p.svg(220, 164)


def piggy(seed=4):
    p = Pen(seed=seed)
    p.circle(80, 70, 42, 29, fill=PAPER)
    p.circle(126, 72, 9.5, 8.5, fill=PAPER)
    p.dot(123.5, 72, 1.5)
    p.dot(128.5, 72, 1.5)
    p.poly([(96, 44), (104, 32), (110, 46)], jit=0.3)
    p.dot(108, 60, 2.2)
    for x in (56, 70, 92, 106):
        p.line((x, 96), (x, 106))
    p.curve([(38, 66), (29, 60), (28, 69), (35, 70), (30, 77)], sw=2.4, jit=0.3)
    p.line((70, 44), (88, 43), sw=3.2)
    p.coin(78, 20, 10)
    p.line((62, 14), (56, 10), sw=2)
    p.line((62, 24), (55, 25), sw=2)
    return p.svg(150, 110)


def coins(seed=41):
    """A coin on its way into the wallet."""
    p = Pen(seed=seed, sw=2.7)
    p.wallet(34, 52, 74, 50)
    p.coin(72, 24, 13)
    p.line((52, 14), (46, 9), sw=2.0, jit=0.2)
    p.line((50, 27), (42, 28), sw=2.0, jit=0.2)
    p.line((92, 14), (98, 9), sw=2.0, jit=0.2)
    p.line((94, 27), (102, 28), sw=2.0, jit=0.2)
    p.sparkle(122, 44, 5, sw=2.0)
    p.sparkle(20, 66, 4, sw=2.0)
    return p.svg(140, 110)


def empty_ledger(seed=42):
    """A blank receipt."""
    p = Pen(seed=seed, sw=2.6)
    pts = [(40, 8), (110, 8), (110, 104)]
    for i, x in enumerate((100, 90, 80, 70, 60, 50)):
        pts.append((x, 95 if i % 2 == 0 else 104))
    pts.append((40, 96))
    p.poly(pts, closed=True, jit=0.4, fill=PAPER)
    p.text(75, 52, 'nothing', size=15, color=TAN)
    p.text(75, 70, 'yet', size=15, color=TAN)
    return p.svg(150, 112)


SINGLE = {
    'logo': logo, 'text': m_text, 'image': m_image, 'video': m_video,
    'cupS': lambda: cup(0, 51), 'cupM': lambda: cup(1, 52), 'cupL': lambda: cup(2, 53),
    'wallet': wallet, 'coinPlus': coin_plus, 'receipt': receipt, 'sliders': sliders,
    'close': close, 'plus': plus, 'minus': minus, 'check': check,
    'checkGreen': lambda: check(color='#4F7042'), 'send': send, 'avatar': avatar, 'robot': robot,
    'underline': underline, 'divider': divider, 'arrowHint': arrow_hint,
    'hero': hero, 'quote': quote, 'stop': stop, 'broke': broke, 'asleep': asleep, 'refused': refused,
    'shrug': shrug, 'oops': oops, 'pretendImage': pretend_image, 'pretendVideo': pretend_video,
    'piggy': piggy, 'coins': coins, 'emptyLedger': empty_ledger,
}
FRAMES = {
    'thinking': (thinking, (61, 62, 63)),
    'painting': (painting, (71, 72, 73)),
    'filming': (filming, (81, 82, 83)),
}


def build():
    single = {name: fn() for name, fn in SINGLE.items()}
    frames = {name: [fn(seed) for seed in seeds] for name, (fn, seeds) in FRAMES.items()}
    return single, frames


def write_js(single, frames):
    head = ('// Generated by ../tools/make_icons.py - do not edit by hand.\n'
            '// Every drawing on the page, as inline SVG. DOODLES are still, DOODLE_FRAMES move.\n')
    body = ('window.DOODLES = ' + json.dumps(single, indent=1, ensure_ascii=False) + ';\n'
            'window.DOODLE_FRAMES = ' + json.dumps(frames, indent=1, ensure_ascii=False) + ';\n')
    with open(OUT, 'w', encoding='utf-8') as f:
        f.write(head + body)
    return len(head + body)


def write_sheet(single, frames, path):
    cells = ''
    for name, svg in list(single.items()) + [(n + ' (frame 1)', f[0]) for n, f in frames.items()]:
        cells += f'<div class="c"><div class="b">{svg}</div><div class="n">{name}</div></div>'
    cells += f'<div class="c dark"><div class="b">{single["send"]}</div><div class="n">send on ink</div></div>'
    page = ('<!doctype html><meta charset="utf-8"><style>body{margin:24px;background:' + PAPER + ';font:13px "Avenir Next",sans-serif;'
            'color:#331B0D}.g{display:flex;flex-wrap:wrap;gap:18px;align-items:flex-end}.c{text-align:center}'
            '.b{padding:10px;background:' + PAPER + ';border:1px dashed #D9CDB8;border-radius:10px;display:inline-block}'
            '.dark .b{background:#331B0D}.n{margin-top:6px;color:#8C7753}svg{display:block;overflow:visible}</style>'
            '<div class="g">' + cells + '</div>')
    with open(path, 'w', encoding='utf-8') as f:
        f.write(page)


if __name__ == '__main__':
    one, many = build()
    size = write_js(one, many)
    print(f'wrote {os.path.normpath(OUT)}: {len(one)} drawings, {len(many)} animated, {size} bytes')
    if '--sheet' in sys.argv:
        sheet = sys.argv[sys.argv.index('--sheet') + 1]
        write_sheet(one, many, sheet)
        print('sheet:', sheet)
