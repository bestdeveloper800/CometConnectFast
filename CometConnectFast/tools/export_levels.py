"""Builds app/src/main/assets/levels.json from the game's level data (levels.pkl parsed from main.gd) and
verifies every solution with the rule simulators before writing."""
import pickle, json, math, sys
from solver import *; from geometry import *
D = pickle.load(open(sys.argv[1], 'rb')); out_path = sys.argv[2]
def unit_nodes(L, view):
    z, p = view
    return {k: [round(v, 5) for v in to_unit(pos, z, p)] for k, pos in L["nodes"].items()}
def wait_ms(lv, ids):
    d = sum(math.dist(lv.nodes[a], lv.nodes[b]) for a, b in zip(ids, ids[1:]))
    return int(d / 520.0 * 1000 * 1.35) + 700
res = {"game": {"package": "com.gruppusmonstri.cometconnect", "engine": "Godot 4.7.2 (GDScript bytecode 4.5)"}, "modes": {}}
report = []
for mode in ("connect", "dots"):
    arr = []
    for i, L in enumerate(D[mode]):
        lv = Level(L)
        route = euler_route(lv) if mode == "connect" else ham_route2(lv)
        ok, why = sim_trail(lv, mode, route_to_taps(lv, route))
        assert route and ok, (mode, i, why)
        strokes = [[route[0]]]
        for j in range(1, len(route)):
            if lv.is_link(route[j-1], route[j]): strokes.append([route[j]])
            else: strokes[-1].append(route[j])
        view = initial_view(L)
        nodes = unit_nodes(L, view)
        assert all(on_screen(tuple(v), 0.0) for v in nodes.values()), (mode, i)
        arr.append({"i": i, "name": L["name"], "recenter": False, "nodes": nodes, "strokes": strokes,
                    "wait": [wait_ms(lv, s) for s in strokes]})
    res["modes"][mode] = arr
arr = []
for i, L in enumerate(D["color"]):
    cl = ColorLevel(L); base, mixed = color_assign(cl); plan = color_plan(cl, base, mixed)
    assert plan and run_color(cl, plan), ("color", i)
    z0, p0 = initial_view(L)
    need = any(not on_screen(to_unit(q, z0, p0), 0.0) for q in L["nodes"].values())
    view = recenter_view(L) if need else (z0, p0)
    nodes = unit_nodes(L, view)
    assert all(on_screen(tuple(v), 0.0) for v in nodes.values()), ("color offscreen", i)
    arr.append({"i": i, "name": L["name"], "recenter": need, "colors": cl.k, "nodes": nodes,
                "actions": [list(a) for a in plan]})
res["modes"]["color"] = arr
json.dump(res, open(out_path, "w"), separators=(",", ":"))
print("written", out_path, {m: len(v) for m, v in res["modes"].items()})
print("recenter levels:", [(a["i"], a["name"]) for a in arr if a["recenter"]])
print("max colours:", max(a["colors"] for a in arr))
