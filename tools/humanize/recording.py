"""Parse a MineRecorder recording and compute the mining profile metrics.

The format is written by src/gametest/java/com/otto/cellescanner/MineRecorder.java:

    M;1;x1 y1 z1 x2 y2 z2
    T;tick;x;y;z;yaw;pitch;keys;state;slot;free;aimed;health
    B;tick;x y z;block

keys bits:  1 W, 2 A, 4 S, 8 D, 16 jump, 32 sneak, 64 sprint, 128 dig, 256 use
state bits: 1 ground, 2 ladder, 4 wall, 8 sprinting, 16 sneaking, 32 screen, 64 bot
"""

import math

KEYS = {
    "W": 1, "A": 2, "S": 4, "D": 8,
    "jump": 16, "sneak": 32, "sprint": 64, "dig": 128,
}

MOVE_MASK = 1 | 2 | 4 | 8
STRAFE_MASK = 2 | 8
LADDER_STATE = 2
SCREEN_STATE = 32

# Bins for the histograms stored in the profile (last count is the overflow).
YAW_SPEED_EDGES = [1, 2, 3, 4, 6, 8, 12, 18, 28, 45, 70]
EPISODE_EDGES = [2, 5, 10, 20, 40, 80, 160, 300]
RUN_EDGES = [1, 2, 4, 8, 16, 40, 100, 300, 1000]
PITCH_EDGES = [-60, -30, -10, 0, 10, 20, 30, 40, 50, 70, 90]


def parse(path):
    """Read one recording file into {"box", "ticks", "breaks"}."""
    ticks, breaks, box = [], [], None
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line:
                continue
            p = line.split(";")
            kind = p[0]
            if kind == "M":
                box = tuple(int(v) for v in p[2].split())
            elif kind == "T":
                aimed = tuple(int(v) for v in p[11].split()) if len(p) > 11 and p[11] else None
                ticks.append({
                    "tick": int(p[1]),
                    "x": float(p[2]), "y": float(p[3]), "z": float(p[4]),
                    "yaw": float(p[5]), "pitch": float(p[6]),
                    "keys": int(p[7]), "state": int(p[8]),
                    "aimed": aimed,
                    "health": float(p[12]) if len(p) > 12 and p[12] else 20.0,
                })
            elif kind == "B":
                breaks.append({
                    "tick": int(p[1]),
                    "pos": tuple(int(v) for v in p[2].split()),
                    "block": p[3],
                })
    return {"box": box, "ticks": ticks, "breaks": breaks}


def cut(rec, lo=None, hi=None):
    """Only the ticks from lo up to, not with, hi. For keeping a part back as a check."""
    def inside(x):
        return (lo is None or x["tick"] >= lo) and (hi is None or x["tick"] < hi)
    return {"box": rec["box"], "ticks": [t for t in rec["ticks"] if inside(t)],
            "breaks": [b for b in rec["breaks"] if inside(b)]}


def wrap(deg):
    while deg > 180.0:
        deg -= 360.0
    while deg < -180.0:
        deg += 360.0
    return deg


def pct(sorted_vals, q):
    """Linear percentile on an already sorted list, q in 0..1."""
    if not sorted_vals:
        return None
    k = (len(sorted_vals) - 1) * q
    lo = int(math.floor(k))
    hi = int(math.ceil(k))
    if lo == hi:
        return sorted_vals[lo]
    return sorted_vals[lo] + (sorted_vals[hi] - sorted_vals[lo]) * (k - lo)


def hist(vals, edges):
    counts = [0] * (len(edges) + 1)
    for v in vals:
        i = 0
        while i < len(edges) and v >= edges[i]:
            i += 1
        counts[i] += 1
    return {"edges": edges, "counts": counts}


def dist(vals, edges=None, digits=2):
    """Count, percentiles and (optionally) a histogram of a value list."""
    v = sorted(vals)
    if not v:
        return {"n": 0, "median": None, "p75": None, "p95": None, "max": None}
    out = {
        "n": len(v),
        "median": round(pct(v, 0.50), digits),
        "p25": round(pct(v, 0.25), digits),
        "p75": round(pct(v, 0.75), digits),
        "p90": round(pct(v, 0.90), digits),
        "p95": round(pct(v, 0.95), digits),
        "max": round(v[-1], digits),
    }
    if edges is not None:
        out["hist"] = hist(v, edges)
    return out


def metric(metrics, path):
    """Look up a dotted path like "key_runs.W.median" in a metrics dict."""
    cur = metrics
    for part in path.split("."):
        if not isinstance(cur, dict) or part not in cur:
            return None
        cur = cur[part]
    return cur


def compute(rec):
    """All metrics for one recording. Nested dicts; None where not measurable."""
    ticks = rec["ticks"]
    breaks = rec["breaks"]
    n = len(ticks)

    dyaw, dpitch, dpos = [], [], []
    pairs = []  # (later tick index, yaw delta) for consecutive ticks only
    for i in range(1, n):
        a, b = ticks[i - 1], ticks[i]
        if b["tick"] != a["tick"] + 1:
            continue
        d = wrap(b["yaw"] - a["yaw"])
        dyaw.append(d)
        dpitch.append(b["pitch"] - a["pitch"])
        dpos.append(math.hypot(b["x"] - a["x"], b["z"] - a["z"]))
        pairs.append((i, d))

    turning = [abs(d) for d in dyaw if abs(d) > 0.5]
    pitch_turn = [abs(d) for d in dpitch if abs(d) > 0.5]

    # Turn episodes: consecutive ticks where the yaw is changing.
    episodes, cur = [], 0.0
    for d in dyaw:
        if abs(d) > 0.5:
            cur += abs(d)
        elif cur:
            episodes.append(cur)
            cur = 0.0
    if cur:
        episodes.append(cur)

    # Pitch per phase. Dig first, then ladder, then walking, then everything else.
    key_pitch = {"dig": [], "ladder": [], "walk": [], "idle": []}
    for t in ticks:
        if t["keys"] & KEYS["dig"]:
            ph = "dig"
        elif t["state"] & LADDER_STATE:
            ph = "ladder"
        elif t["keys"] & MOVE_MASK:
            ph = "walk"
        else:
            ph = "idle"
        key_pitch[ph].append(t["pitch"])
    pitch = {}
    for ph in ("dig", "ladder", "walk", "idle"):
        d = dist(key_pitch[ph], PITCH_EDGES, digits=1)
        if d["n"] == 0:
            d["median"] = None
            d["p25"] = None
            d["p75"] = None
        pitch[ph] = d

    # Key-hold run lengths per key.
    key_runs = {}
    for name, bit in KEYS.items():
        runs, cur = [], 0
        for t in ticks:
            if t["keys"] & bit:
                cur += 1
            elif cur:
                runs.append(cur)
                cur = 0
        if cur:
            runs.append(cur)
        key_runs[name] = dist(runs, RUN_EDGES, digits=2)

    no_move = sum(1 for t in ticks if not (t["keys"] & MOVE_MASK))
    no_move_share = round(no_move / n, 3) if n else None

    hard = [i for i, d in pairs if abs(d) > 2.0]
    strafe = sum(1 for i in hard if ticks[i]["keys"] & STRAFE_MASK)
    strafe_share = round(strafe / len(hard), 3) if hard else None

    dig_ticks = [t for t in ticks if t["keys"] & KEYS["dig"]]
    sneak_dig = sum(1 for t in dig_ticks if t["keys"] & KEYS["sneak"])
    sneak_dig_share = round(sneak_dig / len(dig_ticks), 3) if dig_ticks else None

    moving = [d for d in dpos if d > 0.01]
    move_speed = dist(moving, digits=3) if moving else dist([])

    # How far from the aimed block's center the player stands while looking at
    # a block at foot level or just below (the mining case).
    offsets = []
    for t in ticks:
        if t["aimed"] is None:
            continue
        by = t["aimed"][1]
        fy = math.floor(t["y"])
        if fy - 2 <= by <= fy:
            dx = t["x"] - (t["aimed"][0] + 0.5)
            dz = t["z"] - (t["aimed"][2] + 0.5)
            offsets.append(math.hypot(dx, dz))
    aim_offset = dist(offsets, digits=2)

    minutes = n / 1200.0 if n else 0.0
    bpm = round(len(breaks) / minutes, 1) if minutes > 0 else None

    # Ticks between breaks while actually mining: gap from the previous break
    # (any block) to this one, gaps over 30 ticks dropped (they are walking,
    # turning or errands, not the dig rhythm).
    tbb = {}
    for block in ("minecraft:cobblestone", "minecraft:iron_ore"):
        gaps = []
        for i in range(1, len(breaks)):
            if breaks[i]["block"] == block:
                g = breaks[i]["tick"] - breaks[i - 1]["tick"]
                if g <= 30:
                    gaps.append(g)
        if gaps:
            tbb[block.split(":")[1]] = {"n": len(gaps), "mean": round(sum(gaps) / len(gaps), 2)}
        else:
            tbb[block.split(":")[1]] = {"n": 0, "mean": None}

    return {
        "ticks": n,
        "blocks": len(breaks),
        "blocks_per_minute": bpm,
        "yaw_turn_speed": dist(turning, YAW_SPEED_EDGES),
        "yaw_episode_deg": dist(episodes, EPISODE_EDGES),
        "pitch_turn_speed": dist(pitch_turn, digits=2),
        "pitch": pitch,
        "key_runs": key_runs,
        "no_move_key_share": no_move_share,
        "strafe_hard_turn_share": strafe_share,
        "sneak_dig_share": sneak_dig_share,
        "move_speed": move_speed,
        "aim_offset": aim_offset,
        "ticks_between_breaks": tbb,
    }
