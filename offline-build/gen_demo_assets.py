#!/usr/bin/env python3
"""Generates demo 3D models (.obj) and preview images (.png) used as offline test data."""
import math, os, sys
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

OUT = sys.argv[1]
os.makedirs(OUT, exist_ok=True)


class M:
    def __init__(self):
        self.v = []; self.f = []

    def add_v(self, p):
        self.v.append(tuple(p)); return len(self.v) - 1

    def add_f(self, *idx):
        self.f.append(tuple(idx))

    def merge(self, o, off=(0, 0, 0)):
        base = len(self.v)
        self.v += [(a + off[0], b + off[1], c + off[2]) for a, b, c in o.v]
        self.f += [tuple(i + base for i in fc) for fc in o.f]
        return self

    def save(self, path, title):
        with open(path, 'w') as fh:
            fh.write('# %s - 3D Model Market demo\n' % title)
            for x, y, z in self.v:
                fh.write('v %.5f %.5f %.5f\n' % (x, y, z))
            for fc in self.f:
                fh.write('f ' + ' '.join(str(i + 1) for i in fc) + '\n')


def lathe(profile, seg=48, cap_top=True, cap_bottom=True):
    m = M()
    rings = []
    for r, y in profile:
        ring = [m.add_v((r * math.cos(2 * math.pi * k / seg), y, r * math.sin(2 * math.pi * k / seg))) for k in range(seg)]
        rings.append(ring)
    for a, b in zip(rings, rings[1:]):
        for k in range(seg):
            k2 = (k + 1) % seg
            m.add_f(a[k], a[k2], b[k2], b[k])
    if cap_bottom:
        c = m.add_v((0, profile[0][1], 0))
        for k in range(seg):
            m.add_f(c, rings[0][(k + 1) % seg], rings[0][k])
    if cap_top:
        c = m.add_v((0, profile[-1][1], 0))
        for k in range(seg):
            m.add_f(c, rings[-1][k], rings[-1][(k + 1) % seg])
    return m


def box(sx, sy, sz, c=(0, 0, 0)):
    m = M()
    x0, y0, z0 = c[0] - sx / 2, c[1] - sy / 2, c[2] - sz / 2
    x1, y1, z1 = x0 + sx, y0 + sy, z0 + sz
    P = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0), (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
    for p in P: m.add_v(p)
    for f in [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4), (2, 3, 7, 6), (1, 2, 6, 5), (0, 4, 7, 3)]:
        m.add_f(*f)
    return m


def vase():
    prof = []
    for i in range(41):
        t = i / 40
        y = t * 2.0
        r = 0.35 + 0.35 * math.sin(math.pi * t * 1.15) ** 2 + 0.12 * math.sin(t * 9)
        if t > 0.85: r = 0.32 + (t - 0.85) * 1.6
        prof.append((r, y))
    return lathe(prof, 56, cap_top=False)


def pawn():
    prof = [(0.55, 0), (0.55, 0.1), (0.45, 0.18), (0.42, 0.25), (0.3, 0.32), (0.24, 0.45), (0.2, 0.75), (0.32, 0.82),
            (0.34, 0.86), (0.2, 0.92)]
    for i in range(1, 15):
        a = math.pi * i / 15
        prof.append((0.28 * math.sin(a) + 0.0001, 0.92 + 0.28 - 0.28 * math.cos(a) + 0.05))
    return lathe(prof, 48)


def torus(R=0.8, r=0.33, n=56, m_=28):
    m = M()
    idx = [[m.add_v(((R + r * math.cos(2 * math.pi * j / m_)) * math.cos(2 * math.pi * i / n),
                     r * math.sin(2 * math.pi * j / m_),
                     (R + r * math.cos(2 * math.pi * j / m_)) * math.sin(2 * math.pi * i / n))) for j in range(m_)] for i in range(n)]
    for i in range(n):
        for j in range(m_):
            a, b = idx[i][j], idx[(i + 1) % n][j]
            c, d = idx[(i + 1) % n][(j + 1) % m_], idx[i][(j + 1) % m_]
            m.add_f(a, d, c, b)
    return m


def gear(teeth=14, r0=0.8, r1=1.0, hole=0.25, h=0.3):
    m = M()
    pts = []
    for i in range(teeth * 4):
        a = 2 * math.pi * i / (teeth * 4)
        r = r1 if (i % 4) in (1, 2) else r0
        pts.append((r * math.cos(a), r * math.sin(a)))
    n = len(pts)
    inner = [(hole * math.cos(2 * math.pi * i / n), hole * math.sin(2 * math.pi * i / n)) for i in range(n)]
    T = [m.add_v((x, h / 2, y)) for x, y in pts]
    B = [m.add_v((x, -h / 2, y)) for x, y in pts]
    TI = [m.add_v((x, h / 2, y)) for x, y in inner]
    BI = [m.add_v((x, -h / 2, y)) for x, y in inner]
    for i in range(n):
        j = (i + 1) % n
        m.add_f(T[i], T[j], B[j], B[i])
        m.add_f(TI[j], TI[i], BI[i], BI[j])
        m.add_f(T[j], T[i], TI[i], TI[j])
        m.add_f(B[i], B[j], BI[j], BI[i])
    return m


def tree():
    m = lathe([(0.12, 0), (0.12, 0.6)], 12)
    for k, (y, r, hgt) in enumerate([(0.5, 0.75, 0.8), (0.95, 0.6, 0.7), (1.35, 0.45, 0.65)]):
        m.merge(lathe([(r, 0), (0.0001, hgt)], 9, cap_top=False), (0, y, 0))
    return m


def chair():
    m = M()
    m.merge(box(1.0, 0.1, 1.0, (0, 0.9, 0)))
    for x in (-0.42, 0.42):
        for z in (-0.42, 0.42):
            m.merge(box(0.09, 0.9, 0.09, (x, 0.45, z)))
    m.merge(box(1.0, 0.9, 0.08, (0, 1.4, -0.46)))
    for x in (-0.42, 0.42):
        m.merge(box(0.09, 0.5, 0.09, (x, 1.0, -0.46)))
    return m


def rocket():
    prof = [(0.25, 0), (0.32, 0.15), (0.35, 0.4), (0.35, 1.4), (0.3, 1.75), (0.18, 2.05), (0.0001, 2.3)]
    m = lathe(prof, 40)
    for k in range(4):
        a = math.pi / 2 * k
        ca, sa = math.cos(a), math.sin(a)
        fin = M()
        P = [(0.3, 0.0), (0.75, -0.1), (0.75, 0.15), (0.3, 0.7)]
        for (r, y) in P:
            fin.add_v((r * ca - 0.04 * sa, y, r * sa + 0.04 * ca))
        for (r, y) in P:
            fin.add_v((r * ca + 0.04 * sa, y, r * sa - 0.04 * ca))
        fin.add_f(0, 1, 2, 3); fin.add_f(7, 6, 5, 4)
        for i in range(4):
            j = (i + 1) % 4
            fin.add_f(i, i + 4, j + 4, j)
        m.merge(fin)
    return m


def house():
    m = box(1.6, 1.0, 1.2, (0, 0.5, 0))
    r = M()
    P = [(-0.9, 1.0, -0.7), (0.9, 1.0, -0.7), (0.9, 1.0, 0.7), (-0.9, 1.0, 0.7), (-0.9, 1.7, 0), (0.9, 1.7, 0)]
    for p in P: r.add_v(p)
    r.add_f(0, 4, 5, 1); r.add_f(3, 2, 5, 4); r.add_f(0, 3, 4); r.add_f(1, 5, 2); r.add_f(0, 1, 2, 3)
    m.merge(r)
    m.merge(box(0.22, 0.5, 0.22, (0.45, 1.6, 0.2)))
    m.merge(box(0.35, 0.6, 0.04, (0, 0.3, 0.61)))
    return m


def crystal():
    t = (1 + 5 ** 0.5) / 2
    m = M()
    V = [(-1, t, 0), (1, t, 0), (-1, -t, 0), (1, -t, 0), (0, -1, t), (0, 1, t), (0, -1, -t), (0, 1, -t), (t, 0, -1), (t, 0, 1), (-t, 0, -1), (-t, 0, 1)]
    for v in V: m.add_v((v[0] * 0.6, v[1] * 0.9 + 1.0, v[2] * 0.6))
    F = [(0, 11, 5), (0, 5, 1), (0, 1, 7), (0, 7, 10), (0, 10, 11), (1, 5, 9), (5, 11, 4), (11, 10, 2), (10, 7, 6), (7, 1, 8),
         (3, 9, 4), (3, 4, 2), (3, 2, 6), (3, 6, 8), (3, 8, 9), (4, 9, 5), (2, 4, 11), (6, 2, 10), (8, 6, 7), (9, 8, 1)]
    for f in F: m.add_f(*f)
    return m


def render(m, path, color, bg1, bg2, W=640, H=480):
    S = 2
    w, h = W * S, H * S
    img = Image.new('RGB', (w, h))
    # gradient background
    a = np.linspace(0, 1, h)[:, None]
    c1, c2 = np.array(bg1), np.array(bg2)
    grad = (c1 * (1 - a) + c2 * a)[:, None, :].repeat(w, axis=1).reshape(h, w, 3)
    img = Image.fromarray(grad.astype('uint8'))
    V = np.array(m.v, dtype=float)
    ctr = (V.max(0) + V.min(0)) / 2
    V = V - ctr
    sc = 1.0 / np.abs(V).max()
    V *= sc
    yaw, pitch = math.radians(35), math.radians(24)
    Ry = np.array([[math.cos(yaw), 0, math.sin(yaw)], [0, 1, 0], [-math.sin(yaw), 0, math.cos(yaw)]])
    Rx = np.array([[1, 0, 0], [0, math.cos(pitch), -math.sin(pitch)], [0, math.sin(pitch), math.cos(pitch)]])
    P = V @ Ry.T @ Rx.T
    d = ImageDraw.Draw(img)
    # shadow ellipse
    sh = Image.new('L', (w, h), 0)
    ImageDraw.Draw(sh).ellipse([w * 0.28, h * 0.8, w * 0.72, h * 0.9], fill=90)
    sh = sh.filter(ImageFilter.GaussianBlur(30))
    img.paste((0, 0, 0), mask=sh)
    d = ImageDraw.Draw(img)
    scale = h * 0.36
    faces = []
    L1 = np.array([0.4, 0.7, 0.6]); L1 /= np.linalg.norm(L1)
    L2 = np.array([-0.6, 0.2, 0.4]); L2 /= np.linalg.norm(L2)
    col = np.array(color, dtype=float)
    for f in m.f:
        pts = P[list(f)]
        n = np.cross(pts[1] - pts[0], pts[2] - pts[0])
        ln = np.linalg.norm(n)
        if ln < 1e-12:
            if len(f) > 3:
                n = np.cross(pts[2] - pts[0], pts[3] - pts[0]); ln = np.linalg.norm(n)
            if ln < 1e-12: continue
        n /= ln
        if n[2] < 0:  # two-sided lighting
            n = -n
        lum = 0.32 + 0.6 * max(0, n @ L1) + 0.22 * max(0, n @ L2)
        spec = max(0, n @ ((L1 + np.array([0, 0, 1])) / np.linalg.norm(L1 + np.array([0, 0, 1]))))
        c = np.clip(col * lum + 255 * 0.35 * spec ** 24, 0, 255)
        poly = [(w / 2 + p[0] * scale, h * 0.48 - p[1] * scale) for p in pts]
        faces.append((pts[:, 2].mean(), poly, tuple(int(x) for x in c)))
    faces.sort(key=lambda x: x[0])
    for _, poly, c in faces:
        d.polygon(poly, fill=c, outline=c)
    img = img.resize((W, H), Image.LANCZOS)
    img.save(path, optimize=True)


MODELS = [
    ('vase', vase, (226, 114, 91), (255, 241, 230), (250, 214, 196)),
    ('pawn', pawn, (70, 70, 90), (232, 236, 248), (200, 208, 232)),
    ('donut', torus, (240, 170, 70), (255, 247, 228), (252, 225, 180)),
    ('gear', gear, (120, 130, 150), (233, 238, 245), (196, 206, 222)),
    ('tree', tree, (60, 160, 90), (230, 248, 236), (190, 230, 205)),
    ('chair', chair, (160, 110, 70), (248, 240, 232), (226, 210, 194)),
    ('rocket', rocket, (230, 80, 80), (232, 236, 255), (190, 200, 250)),
    ('house', house, (110, 120, 220), (238, 238, 255), (205, 208, 250)),
    ('crystal', crystal, (130, 90, 230), (243, 236, 255), (215, 200, 250)),
]

for name, fn, col, b1, b2 in MODELS:
    m = fn()
    m.save(os.path.join(OUT, name + '.obj'), name)
    render(m, os.path.join(OUT, name + '.png'), col, b1, b2)
    print(name, len(m.v), 'verts', len(m.f), 'faces')
