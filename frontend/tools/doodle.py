"""Hand-drawn style line drawings (stick figures and small props) as inline SVG.

Everything is drawn with one black pen: smooth curves through slightly shaken points,
round caps, no fills except small solid hands and dots.  Each scene function returns
an <svg> string at its final pixel size, so the line width is the same everywhere.
"""
import html
import math
import random

INK = '#201F1E'
PAPER = '#FCFAF5'   # the page background: the fills of the drawings read it from here
RED = '#D8412F'
TAN = '#8C7753'
HAND = '"Bradley Hand", "Chalkboard SE", "Marker Felt", "Comic Sans MS", cursive'
SANS = '"Avenir Next", "Helvetica Neue", Arial, sans-serif'
MONO = '"SF Mono", Menlo, Consolas, monospace'


def _f(v):
    return f'{v:.1f}'


def _cr(pts, closed=False, k=1.0):
    """Catmull-Rom spline through pts, written as cubic Bezier segments."""
    n = len(pts)
    if n == 2:
        return f'M{_f(pts[0][0])} {_f(pts[0][1])}L{_f(pts[1][0])} {_f(pts[1][1])}'

    def at(i):
        return pts[i % n] if closed else pts[max(0, min(n - 1, i))]

    d = f'M{_f(pts[0][0])} {_f(pts[0][1])}'
    for i in range(n if closed else n - 1):
        p0, p1, p2, p3 = at(i - 1), at(i), at(i + 1), at(i + 2)
        c1 = (p1[0] + (p2[0] - p0[0]) / 6 * k, p1[1] + (p2[1] - p0[1]) / 6 * k)
        c2 = (p2[0] - (p3[0] - p1[0]) / 6 * k, p2[1] - (p3[1] - p1[1]) / 6 * k)
        d += f'C{_f(c1[0])} {_f(c1[1])} {_f(c2[0])} {_f(c2[1])} {_f(p2[0])} {_f(p2[1])}'
    return d + ('Z' if closed else '')


class Pen:
    def __init__(self, seed=1, jit=0.7, sw=3.0, ink=INK, paper=PAPER):
        self.rng = random.Random(seed)
        self.jit = jit
        self.sw = sw
        self.ink = ink
        self.paper = paper
        self.out = []

    # ------------------------------------------------------------ helpers
    def j(self, s=None):
        s = self.jit if s is None else s
        return max(-2.2 * s, min(2.2 * s, self.rng.gauss(0, s)))

    def _style(self, sw=None, stroke=None, fill='none', dash=None, op=None):
        a = (f'fill="{fill}" stroke="{stroke or self.ink}" stroke-width="{_f(sw or self.sw)}" '
             'stroke-linecap="round" stroke-linejoin="round"')
        if dash:
            a += f' stroke-dasharray="{dash}"'
        if op is not None:
            a += f' opacity="{op}"'
        return a

    def raw(self, s):
        self.out.append(s)

    # ------------------------------------------------------------ strokes
    def curve(self, pts, closed=False, jit=None, **st):
        """A smooth stroke through the points, each shaken a little."""
        q = [(x + self.j(jit), y + self.j(jit)) for x, y in pts]
        self.out.append(f'<path d="{_cr(q, closed)}" {self._style(**st)}/>')

    def line(self, a, b, jit=None, **st):
        """A straight stroke that is not quite straight."""
        (x0, y0), (x1, y1) = a, b
        ln = math.hypot(x1 - x0, y1 - y0)
        if ln < 16:
            self.out.append(f'<path d="M{_f(x0)} {_f(y0)}L{_f(x1)} {_f(y1)}" {self._style(**st)}/>')
            return
        nx, ny = -(y1 - y0) / ln, (x1 - x0) / ln
        s = self.jit if jit is None else jit
        bow = self.j(s * 1.4)
        pts = [(x0, y0)]
        for t in (0.33, 0.67):
            w = bow + self.j(s * 0.6)
            pts.append((x0 + (x1 - x0) * t + nx * w, y0 + (y1 - y0) * t + ny * w))
        pts.append((x1, y1))
        self.out.append(f'<path d="{_cr(pts)}" {self._style(**st)}/>')

    def poly(self, pts, closed=False, jit=None, **st):
        """Straight edges with sharp corners; every edge bows a little."""
        s = self.jit if jit is None else jit
        q = [(x + self.j(s), y + self.j(s)) for x, y in pts]
        if closed:
            q.append(q[0])
        d = f'M{_f(q[0][0])} {_f(q[0][1])}'
        for (x0, y0), (x1, y1) in zip(q, q[1:]):
            ln = math.hypot(x1 - x0, y1 - y0) or 1
            nx, ny = -(y1 - y0) / ln, (x1 - x0) / ln
            w = self.j(s * 1.3) if ln > 18 else 0
            d += f'Q{_f((x0 + x1) / 2 + nx * w)} {_f((y0 + y1) / 2 + ny * w)} {_f(x1)} {_f(y1)}'
        self.out.append(f'<path d="{d}{"Z" if closed else ""}" {self._style(**st)}/>')

    def rect(self, x, y, w, h, **st):
        self.poly([(x, y), (x + w, y), (x + w, y + h), (x, y + h)], closed=True, **st)

    def rrect(self, x, y, w, h, r=8, jit=None, **st):
        """A rounded box drawn in one go: bowed edges, quadratic corners."""
        r = min(r, w / 2, h / 2)
        s = self.jit if jit is None else jit
        x0, y0, x1, y1 = x + self.j(s * 0.7), y + self.j(s * 0.7), x + w + self.j(s * 0.7), y + h + self.j(s * 0.7)

        def bow(ax, ay, bx, by):
            ln = math.hypot(bx - ax, by - ay) or 1
            nx, ny = -(by - ay) / ln, (bx - ax) / ln
            wv = self.j(s * 1.1) if ln > 26 else 0
            return f'{_f((ax + bx) / 2 + nx * wv)} {_f((ay + by) / 2 + ny * wv)}'

        A, B = (x0 + r, y0), (x1 - r, y0)
        C, D = (x1, y0 + r), (x1, y1 - r)
        E, F = (x1 - r, y1), (x0 + r, y1)
        G, H = (x0, y1 - r), (x0, y0 + r)
        d = (f'M{_f(A[0])} {_f(A[1])}Q{bow(*A, *B)} {_f(B[0])} {_f(B[1])}Q{_f(x1)} {_f(y0)} {_f(C[0])} {_f(C[1])}'
             f'Q{bow(*C, *D)} {_f(D[0])} {_f(D[1])}Q{_f(x1)} {_f(y1)} {_f(E[0])} {_f(E[1])}'
             f'Q{bow(*E, *F)} {_f(F[0])} {_f(F[1])}Q{_f(x0)} {_f(y1)} {_f(G[0])} {_f(G[1])}'
             f'Q{bow(*G, *H)} {_f(H[0])} {_f(H[1])}Q{_f(x0)} {_f(y0)} {_f(A[0])} {_f(A[1])}Z')
        self.out.append(f'<path d="{d}" {self._style(**st)}/>')

    def circle(self, cx, cy, rx, ry=None, jit=None, **st):
        """A loop whose ends overlap a little, like a circle drawn by hand."""
        ry = rx if ry is None else ry
        n = 11
        a0 = math.radians(-110 + self.rng.uniform(-25, 25))
        over = 0.30
        s = (self.jit if jit is None else jit) * 0.8
        drift = self.rng.uniform(-0.035, 0.035)
        pts = []
        for i in range(n + 1):
            t = i / n
            a = a0 + (2 * math.pi + over) * t
            k = 1 + drift * t
            pts.append((cx + (rx * k + self.j(s)) * math.cos(a), cy + (ry * k + self.j(s)) * math.sin(a)))
        if st.get('fill', 'none') != 'none':
            self.out.append(f'<ellipse cx="{_f(cx)}" cy="{_f(cy)}" rx="{_f(rx)}" ry="{_f(ry)}" fill="{st["fill"]}"/>')
            st = dict(st, fill='none')
        self.out.append(f'<path d="{_cr(pts)}" {self._style(**st)}/>')

    def dot(self, cx, cy, r, color=None):
        rx, ry = r * self.rng.uniform(0.9, 1.12), r * self.rng.uniform(0.9, 1.12)
        self.out.append(f'<ellipse cx="{_f(cx)}" cy="{_f(cy)}" rx="{_f(rx)}" ry="{_f(ry)}" fill="{color or self.ink}"/>')

    def arrow(self, pts, head=9, **st):
        self.curve(pts, **st)
        (x0, y0), (x1, y1) = pts[-2], pts[-1]
        a = math.atan2(y1 - y0, x1 - x0)
        for da in (2.55, -2.55):
            self.line((x1, y1), (x1 + head * math.cos(a + da), y1 + head * math.sin(a + da)), jit=0.2, **st)

    def text(self, x, y, s, size=15, rot=0, anchor='middle', color=None, font=HAND, weight=700, ls=0.3):
        tr = f' transform="rotate({rot} {_f(x)} {_f(y)})"' if rot else ''
        self.out.append(f'<text x="{_f(x)}" y="{_f(y)}" font-family=\'{font}\' font-size="{size}" font-weight="{weight}" '
                        f'letter-spacing="{ls}" text-anchor="{anchor}" fill="{color or self.ink}"{tr}>{html.escape(s)}</text>')

    def svg(self, w, h, cls='doodle'):
        return (f'<svg class="{cls}" width="{w}" height="{h}" viewBox="0 0 {w} {h}" '
                f'xmlns="http://www.w3.org/2000/svg">{"".join(self.out)}</svg>')

    # ------------------------------------------------------------ small things
    def star(self, cx, cy, r, **st):
        pts = []
        a0 = self.rng.uniform(0, 1)
        for i in range(10):
            a = a0 + i * math.pi / 5
            rr = r if i % 2 == 0 else r * 0.45
            pts.append((cx + rr * math.cos(a), cy + rr * math.sin(a)))
        self.poly(pts, closed=True, jit=0.3, **st)

    def sparkle(self, cx, cy, r, **st):
        self.line((cx - r, cy), (cx + r, cy), jit=0.2, **st)
        self.line((cx, cy - r), (cx, cy + r), jit=0.2, **st)

    def rays(self, cx, cy, r0, r1, n=8, a0=0.0, a1=2 * math.pi, **st):
        for i in range(n):
            a = a0 + (a1 - a0) * (i / (n - 1) if a1 - a0 < 2 * math.pi - 0.01 else i / n)
            self.line((cx + r0 * math.cos(a), cy + r0 * math.sin(a)), (cx + r1 * math.cos(a), cy + r1 * math.sin(a)),
                      jit=0.2, **st)

    def zzz(self, x, y, s=1.0, color=None):
        for i, (dx, dy, sz) in enumerate(((0, 0, 13), (11, -13, 16), (25, -29, 20))):
            self.text(x + dx * s, y + dy * s, 'z', size=int(sz * s), rot=-8, color=color)

    def drop(self, x, y, s=1.0, **st):
        self.curve([(x, y - 6 * s), (x + 3.4 * s, y), (x, y + 3.6 * s), (x - 3.4 * s, y), (x, y - 6 * s)], jit=0.2, **st)

    def bubble(self, x, y, w, h, tail=None, **st):
        """A speech bubble; tail = (tx, ty) is where it points."""
        self.rrect(x, y, w, h, r=min(w, h) * 0.42, fill=self.paper, **st)
        if tail:
            tx, ty = tail
            bx = min(max(tx, x + w * 0.25), x + w * 0.75)
            by = y + h if ty > y + h / 2 else y
            self.out.append(f'<path d="M{_f(bx - 9)} {_f(by)}L{_f(bx + 9)} {_f(by)}" stroke="{self.paper}" stroke-width="{_f(self.sw + 2.5)}"/>')
            self.curve([(bx - 9, by), ((bx - 9 + tx) / 2 - 2, (by + ty) / 2), (tx, ty)], jit=0.3, **st)
            self.curve([(tx, ty), ((bx + 9 + tx) / 2 + 2, (by + ty) / 2), (bx + 9, by)], jit=0.3, **st)

    def envelope(self, x, y, w=34, h=23, **st):
        self.rect(x, y, w, h, fill=self.paper, **st)
        self.poly([(x, y), (x + w / 2, y + h * 0.55), (x + w, y)], jit=0.3, **st)

    def coin(self, cx, cy, r=13, label='$', **st):
        self.circle(cx, cy, r, fill=self.paper, **st)
        self.text(cx, cy + r * 0.42, label, size=int(r * 1.25))

    def wallet(self, x, y, w=62, h=42, **st):
        self.rrect(x, y, w, h, r=7, fill=self.paper, **st)
        self.curve([(x + 2, y + h * 0.30), (x + w * 0.5, y + h * 0.36), (x + w - 2, y + h * 0.30)], jit=0.3, **st)
        self.rrect(x + w * 0.62, y + h * 0.42, w * 0.46, h * 0.36, r=5, fill=self.paper, **st)
        self.dot(x + w * 0.74, y + h * 0.60, 2.3)

    # ------------------------------------------------------------ the little person
    def person(self, x, y, s=1.0, face='smile', look=0.0, arm_l=None, arm_r=None, body=62, lean=0.0, hold=True):
        """(x, y) is the base of the neck.  Arms are (dx, dy) of the hand from the shoulder."""
        sw = self.sw
        if body:
            b = body * s
            self.curve([(x - 18 * s + lean * 3, y + b), (x - 16 * s + lean * 2, y + b * 0.52), (x - 12.5 * s + lean, y + 12 * s),
                        (x, y + 1.5 * s), (x + 12.5 * s + lean, y + 12 * s), (x + 16 * s + lean * 2, y + b * 0.52),
                        (x + 18 * s + lean * 3, y + b)], jit=0.5)
        hx, hy = x + lean * 2, y - 19 * s
        self.circle(hx, hy, 19.5 * s, 20.5 * s, fill=self.paper, jit=0.6)
        hands = []
        for side, arm in ((-1, arm_l), (1, arm_r)):
            if not arm:
                continue
            sx, sy = x + side * 13.5 * s, y + 17 * s
            ax, ay = sx + arm[0] * s, sy + arm[1] * s
            bend = arm[2] if len(arm) > 2 else 7
            ln = math.hypot(ax - sx, ay - sy) or 1
            nx, ny = -(ay - sy) / ln, (ax - sx) / ln
            kx, ky = (sx + ax) / 2 + nx * bend * s * side, (sy + ay) / 2 + ny * bend * s * side
            self.curve([(sx, sy), (kx, ky), (ax, ay)], jit=0.4)
            if hold:
                self.dot(ax, ay, 4.3 * s)
            hands.append((ax, ay))
        ox = look * 3.6 * s
        ex, ey = 6.8 * s, hy - 3 * s
        thin = max(1.8, sw * 0.8)
        if face in ('smile', 'flat', 'sad', 'o', 'wavy', 'grin'):
            self.dot(hx - ex + ox, ey, 2.1 * s)
            self.dot(hx + ex + ox, ey, 2.1 * s)
        elif face in ('happy',):
            for sgn in (-1, 1):
                cx = hx + sgn * ex + ox
                self.curve([(cx - 3.4 * s, ey + 1 * s), (cx, ey - 2.6 * s), (cx + 3.4 * s, ey + 1 * s)], jit=0.2, sw=thin)
        elif face in ('sleep',):
            for sgn in (-1, 1):
                cx = hx + sgn * ex + ox
                self.curve([(cx - 3.4 * s, ey - 0.5 * s), (cx, ey + 2.4 * s), (cx + 3.4 * s, ey - 0.5 * s)], jit=0.2, sw=thin)
        elif face in ('dizzy',):
            for sgn in (-1, 1):
                cx = hx + sgn * ex + ox
                self.line((cx - 3 * s, ey - 3 * s), (cx + 3 * s, ey + 3 * s), jit=0.2, sw=thin)
                self.line((cx + 3 * s, ey - 3 * s), (cx - 3 * s, ey + 3 * s), jit=0.2, sw=thin)
        my = hy + 7.5 * s
        mx = hx + ox
        if face in ('smile', 'happy'):
            self.curve([(mx - 5.5 * s, my - 1.2 * s), (mx, my + 2.6 * s), (mx + 5.5 * s, my - 1.2 * s)], jit=0.2, sw=thin)
        elif face == 'grin':
            self.curve([(mx - 7 * s, my - 2 * s), (mx, my + 4.5 * s), (mx + 7 * s, my - 2 * s)], jit=0.2, sw=thin)
        elif face == 'flat':
            self.line((mx - 5 * s, my + 0.5 * s), (mx + 5 * s, my + 0.5 * s), jit=0.2, sw=thin)
        elif face == 'sad':
            self.curve([(mx - 5.5 * s, my + 2.4 * s), (mx, my - 1.2 * s), (mx + 5.5 * s, my + 2.4 * s)], jit=0.2, sw=thin)
        elif face in ('o', 'sleep'):
            self.circle(mx, my + 0.8 * s, 2.6 * s, jit=0.2, sw=thin)
        elif face in ('wavy', 'dizzy'):
            self.curve([(mx - 6.5 * s, my + 1 * s), (mx - 3.2 * s, my - 1.4 * s), (mx, my + 1 * s), (mx + 3.2 * s, my - 1.4 * s),
                        (mx + 6.5 * s, my + 1 * s)], jit=0.2, sw=thin)
        return hands, (hx, hy)
