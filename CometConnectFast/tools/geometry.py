"""Screen mapping derived from main.gd: _reset_pan/_set_pan/_pan_range/_shell_point/_logical_to_screen/_node_at."""
import math
LOG = (960.0, 540.0); PLANET_R = 30.0; PAN_MARGIN = 140.0
def graph_box(pos):
    xs = [p[0] for p in pos]; ys = [p[1] for p in pos]
    return (min(xs), min(ys), max(xs) - min(xs), max(ys) - min(ys))
def initial_view(L):
    """Zoom 1, pan clamped to _pan_range(): what the game shows when a level opens."""
    world = L.get("world", LOG)
    bw = (max(world[0], LOG[0]), max(world[1], LOG[1]))
    pos = [tuple(p) for p in L["nodes"].values()]
    bx, by, bsw, bsh = graph_box(pos)
    zoom = 1.0
    ext = (LOG[0] / zoom, LOG[1] / zoom)
    half = (max(bsw - ext[0], 0) * 0.5 + PAN_MARGIN, max(bsh - ext[1], 0) * 0.5 + PAN_MARGIN)
    c = (bx + bsw / 2 - LOG[0] / 2, by + bsh / 2 - LOG[1] / 2)
    pan = tuple(min(max(0.0, c[i] - half[i]), c[i] + half[i]) for i in range(2))
    return zoom, pan
def recenter_view(L):
    pos = [tuple(p) for p in L["nodes"].values()]
    bx, by, bsw, bsh = graph_box(pos)
    fit = 0.9 * min(LOG[0] / (bsw + PLANET_R * 2 + 60), LOG[1] / (bsh + PLANET_R * 2 + 60))
    world = L.get("world", LOG); bw = (max(world[0], LOG[0]), max(world[1], LOG[1]))
    zmin = max(0.45, min(0.75, 0.95 * min(LOG[0] / bw[0], LOG[1] / bw[1])))
    zoom = max(zmin, min(2.5, min(1.0, fit)))
    ext = (LOG[0] / zoom, LOG[1] / zoom)
    half = (max(bsw - ext[0], 0) * 0.5 + PAN_MARGIN, max(bsh - ext[1], 0) * 0.5 + PAN_MARGIN)
    c = (bx + bsw / 2 - LOG[0] / 2, by + bsh / 2 - LOG[1] / 2)
    want = (bx + bsw / 2 - LOG[0] / 2, by + bsh / 2 - LOG[1] / 2)
    pan = tuple(min(max(want[i], c[i] - half[i]), c[i] + half[i]) for i in range(2))
    return zoom, pan
def to_unit(l, zoom, pan):
    """logical -> fraction of the screen (0..1 each axis), per _logical_to_screen."""
    sx = LOG[0] / 2 + (l[0] - pan[0] - LOG[0] / 2) * zoom
    sy = LOG[1] / 2 + (l[1] - pan[1] - LOG[1] / 2) * zoom
    return sx / LOG[0], sy / LOG[1]
def on_screen(u, margin=0.03): return margin <= u[0] <= 1 - margin and margin <= u[1] <= 1 - margin
def hit_radius_px(W, zoom):
    # _node_at: max(disc*1.2, 18*(W/960)); disc ~ PLANET_R*zoom*(W/960) in x
    k = W / LOG[0]
    return max(PLANET_R * zoom * k * 1.2, 18.0 * k)
def segment_hits(a, b, others, W, H, zoom, pan, steps=None):
    """Which other nodes does a straight finger path a->b pass within hit radius of (pixel space)?"""
    ua = to_unit(a, zoom, pan); ub = to_unit(b, zoom, pan)
    A = (ua[0] * W, ua[1] * H); B = (ub[0] * W, ub[1] * H)
    r = hit_radius_px(W, zoom); out = []
    for nid, p in others.items():
        u = to_unit(p, zoom, pan); P = (u[0] * W, u[1] * H)
        dx, dy = B[0] - A[0], B[1] - A[1]; L2 = dx * dx + dy * dy
        t = 0 if L2 == 0 else max(0, min(1, ((P[0] - A[0]) * dx + (P[1] - A[1]) * dy) / L2))
        q = (A[0] + t * dx, A[1] + t * dy)
        if math.hypot(P[0] - q[0], P[1] - q[1]) <= r: out.append(nid)
    return out
