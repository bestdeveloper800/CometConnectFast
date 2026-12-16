"""Re-solves all 300 levels and checks every solution with the independent rule simulators."""
import pickle, sys
from solver import *
D = pickle.load(open(sys.argv[1], 'rb')); fails = []
for mode in ("connect", "dots"):
    for i, L in enumerate(D[mode]):
        lv = Level(L); r = euler_route(lv) if mode == "connect" else ham_route2(lv)
        ok, why = sim_trail(lv, mode, route_to_taps(lv, r)) if r else (False, "no solution")
        if not ok: fails.append((mode, i, why))
for i, L in enumerate(D["color"]):
    cl = ColorLevel(L); a = color_assign(cl)
    plan = color_plan(cl, *a) if a else None
    if not (plan and run_color(cl, plan)): fails.append(("color", i, "no valid plan"))
print("levels checked:", sum(len(D[m]) for m in ("connect", "dots", "color")), "| failures:", fails)
sys.exit(1 if fails else 0)
