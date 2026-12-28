#!/usr/bin/env python3
"""Write a human profile JSON from one recording, with the pass/fail tolerances.

Usage:
    python3 tools/humanize/extract.py <recording.csv> [--label NAME] [--out FILE]

The rules are stored in the JSON as absolute bounds around the reference value
(lo and/or hi), so compare.py needs nothing else to gate a bot run.
"""

import argparse
import json
import os
import sys
from datetime import date

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import recording


def build_rules(m):
    """Tolerances around the reference metrics, wide around medians on purpose.

    One recording of one person is a reference, not the distribution, so the
    bands are loose. The caps (p95, max) are the ones that catch tells.
    """

    def around(path, lo_f, hi_f):
        v = recording.metric(m, path)
        if v is None:
            return None
        out = {}
        if lo_f is not None:
            out["lo"] = round(v * lo_f, 3)
        if hi_f is not None:
            out["hi"] = round(v * hi_f, 3)
        return out

    def at_most(path, f):
        v = recording.metric(m, path)
        return {"hi": round(v * f, 3)} if v is not None else None

    spec = {
        # The turn shape: speed while turning, episode sizes, and no head snaps.
        "yaw_turn_speed.median": around("yaw_turn_speed.median", 0.70, 1.50),
        "yaw_turn_speed.p95": at_most("yaw_turn_speed.p95", 1.55),
        "yaw_turn_speed.max": at_most("yaw_turn_speed.max", 1.20),
        "yaw_episode_deg.median": around("yaw_episode_deg.median", 0.62, 1.50),
        "yaw_episode_deg.p75": around("yaw_episode_deg.p75", 0.55, 1.50),
        # Where the eyes are: steady down band while digging, horizon when walking.
        "pitch.dig.median": around("pitch.dig.median", 0.85, 1.15),
        "pitch.walk.median": around("pitch.walk.median", 0.65, 1.40),
        # Body: W held, strafing through turns, sneaking while digging, slow pace.
        "no_move_key_share": around("no_move_key_share", 0.50, 1.70),
        "strafe_hard_turn_share": around("strafe_hard_turn_share", 0.58, 1.35),
        "sneak_dig_share": around("sneak_dig_share", 0.65, 1.20),
        "move_speed.median": around("move_speed.median", 0.60, 1.45),
        "key_runs.W.median": around("key_runs.W.median", 0.40, 2.20),
        "key_runs.A.median": around("key_runs.A.median", 0.40, 2.20),
        "key_runs.D.median": around("key_runs.D.median", 0.40, 2.20),
        "aim_offset.median": around("aim_offset.median", 0.75, 1.30),
        # Output: the bot must stay at least as productive as the plan says.
        "blocks_per_minute": {"lo": 55.0},
        "ticks_between_breaks.cobblestone.mean": around("ticks_between_breaks.cobblestone.mean", 0.94, 1.10),
        "ticks_between_breaks.iron_ore.mean": around("ticks_between_breaks.iron_ore.mean", 0.85, 1.20),
    }
    return {k: v for k, v in spec.items() if v is not None}


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("csv")
    ap.add_argument("--label", default=None)
    ap.add_argument("--out", default=None)
    ap.add_argument("--from-tick", type=int)
    ap.add_argument("--to-tick", type=int)
    args = ap.parse_args()

    rec = recording.cut(recording.parse(args.csv), args.from_tick, args.to_tick)
    m = recording.compute(rec)
    label = args.label or os.path.basename(args.csv)
    profile = {
        "label": label,
        "source": os.path.basename(args.csv),
        "created": date.today().isoformat(),
        "metrics": m,
        "rules": build_rules(m),
    }
    text = json.dumps(profile, indent=1)
    if args.out:
        with open(args.out, "w", encoding="utf-8") as f:
            f.write(text + "\n")
        print(f"wrote {args.out} ({len(m)} metric groups, {len(profile['rules'])} rules)")
    else:
        print(text)


if __name__ == "__main__":
    main()
