"""Comet Connect solvers, ported from the game's own GDScript (main.gd, Godot 4.7.2 export).
Sources: _wormhole_euler_route/_euler_dfs (connect), _wormhole_ham_route/_ham_dfs (dots),
_color_walk + _apply_color/_mix_color/_conflict_kind/_neb_blocked (color)."""
import sys, pickle, json
sys.setrecursionlimit(10000)

def key(a, b): return a + "-" + b if a < b else b + "-" + a

class Level:
    def __init__(s, L):
        s.L = L; s.nodes = L["nodes"]; s.edges = [list(e) for e in L["edges"]]
        s.winds = L.get("winds", []); s.pulsars = L.get("pulsars", {})
        s.worm = L.get("wormholes", []); s.bh = L.get("black_holes", [])
    def has_edge(s, a, b): return any((e[0]==a and e[1]==b) or (e[0]==b and e[1]==a) for e in s.edges)
    def wind_blocks(s, a, b): return any(w[0]==b and w[1]==a for w in s.winds)
    def partner(s, i):
        for p in s.worm:
            if p[0]==i: return p[1]
            if p[1]==i: return p[0]
        return ""
    def is_portal(s, i): return s.partner(i) != ""
    def is_link(s, a, b): return s.partner(a)==b and not s.has_edge(a, b)
    def pulsar_open(s, i, k):
        if i not in s.pulsars: return True
        par = 1 if s.pulsars[i] == "odd" else 0
        return par == (k & 1)
    def bh_at(s, i):
        for k, b in enumerate(s.bh):
            if i in b["near"]: return k
        return -1
    def ordinary_total(s): return len(s.nodes) - 2*len(s.worm)

def euler_route(lv):
    E = lv.edges; full = (1 << len(E)) - 1
    adj = {i: [] for i in lv.nodes}
    for k, e in enumerate(E):
        if not lv.wind_blocks(e[0], e[1]): adj[e[0]].append((e[1], k))
        if not lv.wind_blocks(e[1], e[0]): adj[e[1]].append((e[0], k))
    failed = set()
    def dfs(at, mask, trail):
        if mask == full: return lv.bh_at(at) < 0
        fk = (at, mask)
        if fk in failed: return False
        pc = bin(mask).count("1")
        for nb, k in adj[at]:
            if (mask >> k) & 1: continue
            nm = mask | (1 << k)
            if not lv.pulsar_open(nb, pc + 1): continue
            jump = nm != full and lv.is_portal(nb)
            landed = lv.partner(nb) if jump else nb
            trail.append(nb)
            if jump: trail.append(landed)
            if dfs(landed, nm, trail): return True
            trail.pop()
            if jump: trail.pop()
        failed.add(fk); return False
    for s in lv.nodes:
        if lv.is_portal(s) or not lv.pulsar_open(s, 1): continue
        tr = [s]
        if dfs(s, 0, tr): return tr
    return []

def ham_route(lv):
    adj = {i: [] for i in lv.nodes}
    for e in lv.edges:
        if not lv.wind_blocks(e[0], e[1]): adj[e[0]].append(e[1])
        if not lv.wind_blocks(e[1], e[0]): adj[e[1]].append(e[0])
    total = lv.ordinary_total(); failed = set()
    def dfs(at, seen, route, flown, steps):
        if len(seen) == total: return lv.bh_at(at) < 0
        fk = (at, frozenset(seen), frozenset(flown), steps & 1)
        if fk in failed: return False
        for nb in adj[at]:
            portal = lv.is_portal(nb)
            if not portal and nb in seen: continue
            if not lv.pulsar_open(nb, steps + 1): continue
            lk = key(at, nb); tracked = portal or lv.is_portal(at)
            if tracked and lk in flown: continue
            if tracked: flown.add(lk)
            if not portal: seen.add(nb)
            route.append(nb)
            landed = lv.partner(nb) if portal else nb
            if portal: route.append(landed)
            if dfs(landed, seen, route, flown, steps + 1): return True
            if tracked: flown.discard(lk)
            if portal: route.pop()
            route.pop()
            if not portal: seen.discard(nb)
        failed.add(fk); return False
    for s in lv.nodes:
        if lv.is_portal(s) or not lv.pulsar_open(s, 1): continue
        if dfs(s, {s}, [s], set(), 0): pass
        # dfs mutates route in place; rebuild by re-running with a holder
    return None

def ham_route2(lv):
    adj = {i: [] for i in lv.nodes}
    for e in lv.edges:
        if not lv.wind_blocks(e[0], e[1]): adj[e[0]].append(e[1])
        if not lv.wind_blocks(e[1], e[0]): adj[e[1]].append(e[0])
    total = lv.ordinary_total(); failed = set()
    def dfs(at, seen, route, flown, steps):
        if len(seen) == total: return lv.bh_at(at) < 0
        fk = (at, frozenset(seen), frozenset(flown), steps & 1)
        if fk in failed: return False
        for nb in adj[at]:
            portal = lv.is_portal(nb)
            if not portal and nb in seen: continue
            if not lv.pulsar_open(nb, steps + 1): continue
            lk = key(at, nb); tracked = portal or lv.is_portal(at)
            if tracked and lk in flown: continue
            if tracked: flown.add(lk)
            if not portal: seen.add(nb)
            route.append(nb)
            landed = lv.partner(nb) if portal else nb
            if portal: route.append(landed)
            if dfs(landed, seen, route, flown, steps + 1): return True
            if tracked: flown.discard(lk)
            if portal: route.pop()
            route.pop()
            if not portal: seen.discard(nb)
        failed.add(fk); return False
    for s in lv.nodes:
        if lv.is_portal(s) or not lv.pulsar_open(s, 1): continue
        route = [s]
        if dfs(s, {s}, route, set(), 0): return route
    return []

# ---- trail simulator: mirrors _press_trail/_trail_step/_stroke_outcome ----
def sim_trail(lv, mode, route):
    """route = taps list as the player drags (landing nodes after a wormhole are NOT included).
    Returns (outcome, reason)."""
    tr = []; used = {}; complete = False
    def steps_made():
        if mode == "connect": return len(used)
        return sum(1 for i in range(1, len(tr)) if not lv.is_link(tr[i-1], tr[i]))
    def flown(a, b):
        for i in range(len(tr)-1):
            if (tr[i]==a and tr[i+1]==b) or (tr[i]==b and tr[i+1]==a): return lv.has_edge(a, b)
        return False
    first = route[0]
    if lv.is_portal(first): return False, "start on portal"
    if not lv.pulsar_open(first, 1): return False, "start pulsar dark"
    tr.append(first); done = False
    for nid in route[1:]:
        if done: return False, "moves after completion"
        if nid == tr[-1]: continue
        if not lv.has_edge(tr[-1], nid): return False, f"no edge {tr[-1]}->{nid}"
        if lv.wind_blocks(tr[-1], nid): return False, f"wind {tr[-1]}->{nid}"
        if not lv.pulsar_open(nid, steps_made() + 1): return False, f"pulsar dark at {nid}"
        jump = False
        if mode == "connect":
            k = key(tr[-1], nid)
            if k in used: return False, "edge reused"
            used[k] = True; tr.append(nid)
            if len(used) == len(lv.edges): complete = True; done = True
            else: jump = lv.is_portal(nid)
        else:
            if nid in tr and not lv.is_portal(nid): return False, "revisit"
            if flown(tr[-1], nid): return False, "edge flown"
            tr.append(nid)
            tot = sum(1 for x in tr if not lv.is_portal(x))
            done = tot == lv.ordinary_total()
            jump = (not done) and lv.is_portal(nid)
        if jump:
            tr.append(lv.partner(nid)); done = False
    if mode == "connect": fin = complete
    else: fin = sum(1 for x in tr if not lv.is_portal(x)) == lv.ordinary_total()
    if not fin: return False, "incomplete"
    if lv.bh_at(tr[-1]) >= 0: return False, "ended in black hole"
    return True, "win"

def route_to_taps(lv, route):
    """Drop the auto-landing node after each wormhole entry (the game appends it itself)."""
    out = []
    for i, n in enumerate(route):
        if i > 0 and lv.is_link(route[i-1], n): continue
        out.append(n)
    return out

# ---- colour ----
class ColorLevel:
    def __init__(s, L):
        s.L = L; s.ids = list(L["nodes"].keys()); s.E = L["edges"]; s.k = int(L["colors"])
        s.uses = L.get("uses"); s.mag = set(L.get("magnetic", [])); s.grav = L.get("gravity", [])
        s.novas = L.get("novas", []); s.neb = L.get("nebulae", []); s.inv = L.get("invert")
        s.near_nova = set(x for nv in s.novas for x in nv["near"])
    def pull(s, i):
        for p in s.grav:
            if p[0]==i: return p[1]
            if p[1]==i: return p[0]
        return ""
    def is_pull_line(s, e):
        return any((p[0]==e[0] and p[1]==e[1]) or (p[0]==e[1] and p[1]==e[0]) for p in s.grav)
    def invert(s, c): return int(s.inv[c]) if s.inv is not None else (c + 1) % s.k
    def cap(s, c):
        if s.uses is None or c not in s.uses: return None
        return int(s.uses[c])

class ColorSim:
    """Mirrors _apply_color/_mix_color/_after_paint. Taps: ('sel', c) or ('tap', node)."""
    def __init__(s, cl): s.cl = cl; s.col = {}; s.mix = {}; s.sel = 0; s.nova = False; s.won = False; s.failed = False
    def left(s, c):
        cap = s.cl.cap(c)
        if cap is None: return -1
        n = sum(1 for i in s.col if s.col[i] == c) + sum(1 for i in s.mix if s.mix[i] == c)
        return max(cap - n, 0)
    def neb_state(s, i):
        if i not in s.col: return 0
        m = 1 << s.col[i]
        if i in s.mix: m |= 1 << s.mix[i]
        return m
    def neb_blocked(s, ids, new_mask):
        for n, nb in enumerate(s.cl.neb):
            cluster = nb["planets"]
            if not any(i in cluster for i in ids): continue
            states = {new_mask}
            for p in cluster:
                if p not in ids:
                    st = s.neb_state(p)
                    if st: states.add(st)
            if len(states) > int(nb["max"]): return n
        return -1
    def shown_pair(s, i):
        a = s.col[i]; b = s.mix.get(i, -1)
        if s.nova and i in s.cl.near_nova:
            a = s.cl.invert(a)
            if b >= 0: b = s.cl.invert(b)
        return a, b
    def eff_mask(s, i):
        if i not in s.col: return 0
        a, b = s.shown_pair(i); m = 1 << a
        if b >= 0: m |= 1 << b
        return m
    def conflict(s):
        for e in s.cl.E:
            a = s.eff_mask(e[0]); b = s.eff_mask(e[1])
            if a and b and a == b and not s.cl.is_pull_line(e): return True
        return False
    def can_still_mix(s):
        for i in s.cl.mag:
            if i in s.col and i not in s.mix:
                for c in range(s.cl.k):
                    if c != s.col[i] and s.left(c) != 0: return True
        return False
    def after(s):
        allp = all(i in s.col for i in s.cl.ids)
        if allp and not s.nova and s.cl.novas: s.nova = True
        if allp and not s.conflict(): s.won = True
        elif allp and not s.can_still_mix(): s.failed = True
    def do(s, act):
        if s.won or s.failed: return "ignored"
        if act[0] == "sel": s.sel = act[1]; return "ok"
        i = act[1]
        if i in s.col:
            if i not in s.cl.mag or i in s.mix or s.sel == s.col[i] or s.left(s.sel) == 0: return "refused"
            if s.neb_blocked([i], (1 << s.col[i]) | (1 << s.sel)) >= 0: return "refused"
            s.mix[i] = s.sel; s.after(); return "ok"
        pull = s.cl.pull(i)
        if s.left(s.sel) == 0 or (pull != "" and s.left(s.sel) == 1): return "refused"
        if s.neb_blocked([i] if pull == "" else [i, pull], 1 << s.sel) >= 0: return "refused"
        s.col[i] = s.sel
        if pull != "": s.col[pull] = s.sel
        s.after(); return "ok"

def color_assign(cl):
    ids = cl.ids; k = cl.k
    deg = {i: 0 for i in ids}
    adj = {i: set() for i in ids}
    for a, b in cl.E:
        adj[a].add(b); adj[b].add(a)
    pull_of = {i: cl.pull(i) for i in ids}
    caps = [cl.cap(c) for c in range(k)]
    base = {}; mixed = {}
    used = [0] * k
    order = sorted(ids, key=lambda i: -len(adj[i]))
    def shown(i, c, m):
        if i in cl.near_nova:
            c = cl.invert(c); m = cl.invert(m) if m >= 0 else -1
        return (1 << c) | ((1 << m) if m >= 0 else 0)
    def pull_edge(a, b): return cl.is_pull_line([a, b])
    def ok_node(i, c, m):
        mk = shown(i, c, m)
        for j in adj[i]:
            if j in base and not pull_edge(i, j):
                if shown(j, base[j], mixed.get(j, -1)) == mk: return False
        return True
    def neb_ok():
        for nb in cl.neb:
            st = set()
            for p in nb["planets"]:
                if p in base:
                    st.add((1 << base[p]) | ((1 << mixed[p]) if p in mixed else 0))
            if len(st) > int(nb["max"]): return False
        return True
    def fits(c, n):
        return caps[c] is None or used[c] + n <= caps[c]
    def dfs(idx):
        if idx == len(order): return True
        i = order[idx]
        if i in base: return dfs(idx + 1)
        pr = pull_of[i]
        for c in range(k):
            need = 2 if pr else 1
            if not fits(c, need): continue
            for m in ([-1] + [x for x in range(k) if x != c]) if i in cl.mag else [-1]:
                if m >= 0 and not fits(c, need) : continue
                cost = [0]*k; cost[c] += need
                if m >= 0: cost[m] += 1
                if any(caps[x] is not None and used[x] + cost[x] > caps[x] for x in range(k)): continue
                base[i] = c; 
                if m >= 0: mixed[i] = m
                if pr: base[pr] = c
                for x in range(k): used[x] += cost[x]
                good = ok_node(i, c, m) and (not pr or ok_node(pr, c, -1)) and neb_ok()
                if good and dfs(idx + 1): return True
                for x in range(k): used[x] -= cost[x]
                del base[i]; mixed.pop(i, None)
                if pr: del base[pr]
        return False
    if not dfs(0): return None
    return dict(base), dict(mixed)

def color_plan(cl, base, mixed):
    """Order actions to satisfy the game's live rules; prefer grouped by colour (fewest palette taps)."""
    def build(order_paint, order_mix):
        acts = []; cur = None
        def sel(c):
            nonlocal cur
            if cur != c: acts.append(("sel", c)); cur = c
        for c, i in order_paint: sel(c); acts.append(("tap", i))
        for c, i in order_mix: sel(c); acts.append(("tap", i))
        return acts
    painted_nodes = []
    seen = set()
    for i in cl.ids:
        if i in seen: continue
        pr = cl.pull(i); seen.add(i)
        if pr: seen.add(pr)
        painted_nodes.append(i)
    pa = sorted(((base[i], i) for i in painted_nodes), key=lambda t: (t[0], cl.ids.index(t[1])))
    mx = sorted(((m, i) for i, m in mixed.items()), key=lambda t: (t[0], cl.ids.index(t[1])))
    acts = build(pa, mx)
    if run_color(cl, acts): return acts
    # fallback: per-node paint then immediate mix, DFS over orders (nebula blocking)
    nodes = list(painted_nodes)
    import itertools
    def rec(done, acts_so_far, sim_state):
        pass
    from functools import lru_cache
    best = None
    def search(remaining, acts):
        nonlocal best
        if best is not None: return
        if not remaining:
            if run_color(cl, acts): best = list(acts)
            return
        for i in list(remaining):
            seq = []
            seq.append(("sel", base[i])); seq.append(("tap", i))
            if i in mixed: seq.append(("sel", mixed[i])); seq.append(("tap", i))
            trial = acts + seq
            r = run_color(cl, trial, partial=True)
            if r:
                search([x for x in remaining if x != i], trial)
    search(nodes, [])
    return best

def run_color(cl, acts, partial=False):
    sim = ColorSim(cl)
    for a in acts:
        r = sim.do(a)
        if r == "refused": return False
        if sim.failed: return False
    return True if partial else sim.won

def solve_all(D):
    out = {}
    for mode in ("connect", "dots"):
        out[mode] = []
        for L in D[mode]:
            lv = Level(L)
            route = euler_route(lv) if mode == "connect" else ham_route2(lv)
            taps = route_to_taps(lv, route) if route else []
            out[mode].append({"name": L["name"], "taps": taps})
    out["color"] = []
    for L in D["color"]:
        cl = ColorLevel(L); r = color_assign(cl)
        plan = color_plan(cl, *r) if r else None
        out["color"].append({"name": L["name"], "colors": cl.k, "plan": plan})
    return out
