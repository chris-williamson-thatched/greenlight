"""M4 aim helper: panel px (from 'SLIDER_BOUNDS name=<n> l t r b') -> screen 0..1 by a homography fitted from
'PANEL_TAP x y' lines logged for presses on empty panel spots below the controls (no button is pressed).
Every driver starts from DEBUG_RESET; the fit is cached in <out>/aim.json."""
import json, os, re, shlex, subprocess, sys, time
import numpy as np
EADB, P = "tools/eadb", "ai.thatched.greenlight"
def sh(*a, binary=False): return subprocess.run(a, capture_output=True, text=not binary).stdout
LIVE = {}  # latest SLIDER_BOUNDS per control: the layout moves (Greenlit banner pushes rows down) and re-logs
def logs():
    t = sh(EADB, "logcat", "-d", "-s", "Greenlight")
    for n, *v in re.findall(r"SLIDER_BOUNDS name=(\w+) l=([\d.]+) t=([\d.]+) r=([\d.]+) b=([\d.]+)", t): LIVE[n] = tuple(map(float, v))
    w = re.findall(r"WINDOW_BOUNDS .*", t)
    if w: LIVE["_wb"] = w[-1]  # last window bounds survive logcat -c
    return t
def clear(): logs(); sh(EADB, "logcat", "-c")
# adb shell joins args into one device command line: quote each, or "--es text two words" drops the extra
def bcast(action, *extra): sh(EADB, "shell", "am", "broadcast", "-a", f"{P}.{action}", *map(shlex.quote, extra))
def tap(u, v, hold=200, wait=1.5):
    sh("pico-cli", "emulator", "input", "tap", "--source", "controller", "--hand", "right", "--x", f"{u:.4f}", "--y", f"{v:.4f}", "--hold-ms", str(hold))
    time.sleep(wait)
def wait_for(token, secs=20):
    for _ in range(int(secs * 2)):
        t = logs()
        if token in t: return t
        time.sleep(0.5)
    sys.exit(f"no {token} in {secs} s")
def reset(): clear(); bcast("DEBUG_RESET"); return wait_for("RESET_DONE")
def open_asset(name): clear(); bcast("DEBUG_OPEN", "--es", "name", name); t = wait_for("OPEN_DONE"); time.sleep(1.5); return t
def bounds():
    """Relaunch so every bounds(name) modifier logs once; returns {name: (l, t, r, b)}."""
    clear(); sh(EADB, "shell", "am", "force-stop", P)
    sh(EADB, "shell", "monkey", "-p", P, "-c", "android.intent.category.LAUNCHER", "1"); time.sleep(15)
    b = {n: tuple(map(float, v)) for n, *v in re.findall(r"SLIDER_BOUNDS name=(\w+) l=([\d.]+) t=([\d.]+) r=([\d.]+) b=([\d.]+)", logs())}
    if "stamp" not in b: sys.exit("no SLIDER_BOUNDS name=stamp; Fix: debug build must pass debugLog to ReviewControlWindow")
    return b
def calibrate(out):
    cache = f"{out}/aim.json"
    if os.path.exists(cache): d = json.load(open(cache)); return np.array(d["H"]), {k: tuple(v) for k, v in d["bounds"].items()}
    b = bounds(); reset()
    pairs = []
    # empty card spots (right of Export and Confirm, the Part row): screen guesses, corrected by the fit
    for u, v in ((0.52, 0.33), (0.60, 0.33), (0.68, 0.33), (0.66, 0.28), (0.71, 0.28), (0.37, 0.20), (0.66, 0.20)):
        if True:
            clear(); tap(u, v); m = re.findall(r"PANEL_TAP x=([-\d.]+) y=([-\d.]+)", logs())
            if m: pairs.append(((float(m[-1][0]), float(m[-1][1])), (u, v)))
    if len(pairs) < 4: sys.exit(f"calibration got {len(pairs)} panel presses; Fix: move the strip onto the panel")
    A = []
    for (x, y), (u, v) in pairs:
        A.append([x, y, 1, 0, 0, 0, -u * x, -u * y, -u]); A.append([0, 0, 0, x, y, 1, -v * x, -v * y, -v])
    H = np.linalg.svd(np.array(A))[2][-1].reshape(3, 3)
    res = max(np.linalg.norm(proj(H, *p) - np.array(s)) for p, s in pairs)
    json.dump({"H": H.tolist(), "bounds": b, "pairs": pairs, "residual": res}, open(cache, "w"))
    print(f"calibration: {len(pairs)}/7 panel presses, residual {res:.5f}")
    return H, b
def proj(H, x, y):
    w = H @ np.array([x, y, 1.0]); return w[:2] / w[2]
def aim(H, b, name, fx=0.5, fy=0.5):
    logs(); l, t, r, bb = LIVE.get(name, b[name]); return proj(H, l + fx * (r - l), t + fy * (bb - t))
