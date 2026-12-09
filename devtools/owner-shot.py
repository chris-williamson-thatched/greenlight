"""Owner shot P1: FilterBottle cached review, explode 1.0, the bracket card tapped (lime highlight + SELECT_DONE),
then the model brought closer in place so the part fills the frame.
Owner shot M6 (--m6): diff-v2 open, the Compare toggle pressed (added/changed/removed tints + legend), then framed.
Framing: the grow is re-solved from the logged INSPECT_FRAME span so the model fills SPAN of the frame height.
usage: /usr/bin/python3 tools/owner-shot.py [--m6] <aim dir> <out png> [grow] [pitch] [explode]"""
import sys, time
sys.path.insert(0, "tools"); from m4aim import *
m6 = "--m6" in sys.argv; argv = [a for a in sys.argv if a != "--m6"]
out, png = argv[1], argv[2]
grow, pitch, ex = (float(x) for x in (argv[3:] + ["1.8", "25", "1.0"][len(argv[3:]):]))
SPAN = 0.5  # P1 shot (grow 1.8) left the model at ~0.2 of the frame height
def frame(grow, pitch):
    """DEBUG_INSPECT with section off; grow only up from the logged span (it over-reports the on-screen height, so never shrink)."""
    for _ in range(2):
        clear(); bcast("DEBUG_INSPECT", "--ez", "section", "false", "--ef", "grow", str(grow), "--ef", "pitch", str(pitch))
        t = wait_for("INSPECT_DONE", 20); time.sleep(1.0)
        m = re.findall(r"INSPECT_FRAME .*span=([\d.]+)", logs() + t)
        span = float(m[-1]) if m else 0
        print("frame grow", round(grow, 2), "span", span)
        if not span or span >= SPAN - 0.06: break
        grow *= SPAN / span
    return grow
H, b = calibrate(out)
if m6:
    reset(); open_asset("diff-v2"); time.sleep(1.0)
    logs(); c = LIVE.get("compare", b.get("compare"))
    clear()
    if c: tap(*aim(H, {**b, "compare": c}, "compare"), wait=2.0)  # aim reads b[name] eagerly
    if "DIFF_DONE" not in logs(): print("compare tap missed; DEBUG_DIFF"); bcast("DEBUG_DIFF")
    print([x.split("Greenlight: ")[-1] for x in wait_for("DIFF_DONE", 20).splitlines() if "DIFF_DONE" in x][-1])
    grow = frame(grow, pitch); time.sleep(2.0)
    if ex > 0: clear(); tap(*aim(H, b, "explode", fx=min(ex, 0.97)), wait=3.0); print([x.split("Greenlight: ")[-1] for x in logs().splitlines() if "explode factor" in x][-1:])
    open(png, "wb").write(sh(EADB, "exec-out", "screencap", "-p", binary=True)); print("saved", png, "grow", grow, "pitch", pitch)
    sys.exit(0)
reset(); open_asset("FilterBottle")
clear(); bcast("DEBUG_AI_REVIEW", "--es", "file", "FilterBottle.glb", "--ez", "offline", "true")
t = wait_for("AI_REVIEW_DONE", 60); time.sleep(1.5)
print([x.split("Greenlight: ")[-1] for x in t.splitlines() if "AI_REVIEW_DONE" in x][-1])
tap(*aim(H, b, "explode", fx=min(ex, 0.97)), wait=2.0)  # fx=1.0 lands past the knob track
label = ""
for k in range(4):  # the whole card row selects; Keep sits at its right end, so press well left of Keep
    l, t_, r_, bb = LIVE.get(f"keep{k}", b.get(f"keep{k}", (0, 0, 0, 0)))
    if not r_: break
    clear(); tap(*proj(H, l - 250, (t_ + bb) / 2), wait=2.0)
    hit = [x.split("Greenlight: ")[-1] for x in logs().splitlines() if "SELECT_DONE" in x]
    label = hit[-1] if hit else "none"; print("card", k, label)
    if "bracket" in label.lower(): break
grow = frame(grow, pitch); time.sleep(2.0)
tap(*aim(H, b, "explode", fx=min(ex, 0.97)), wait=3.0)  # inspect re-lays the model; explode again on top
open(png, "wb").write(sh(EADB, "exec-out", "screencap", "-p", binary=True)); print("saved", png, "grow", grow, "pitch", pitch)
