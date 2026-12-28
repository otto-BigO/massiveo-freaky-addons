#!/usr/bin/env python3
"""Extract motion episodes from a recording into the resource HumanModel reads.

Usage:
    python3 tools/humanize/episodes.py <recording.csv> --out src/main/resources/humanize/episodes.json

The JSON holds:
  yawEpisodes  one array per turn episode (consecutive ticks with |yaw delta| > 0.5),
               each entry the absolute yaw change in degrees that tick
  wRuns        lengths (ticks) of W key runs
  wGaps        gaps between W runs
  aRuns        lengths of A key runs
  dRuns        lengths of D key runs
  sneakRuns    lengths of sneak key runs
  sneakGaps    gaps between them
"""

import argparse
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import recording


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("csv")
    ap.add_argument("--out", required=True)
    ap.add_argument("--from-tick", type=int)
    ap.add_argument("--to-tick", type=int)
    args = ap.parse_args()

    rec = recording.cut(recording.parse(args.csv), args.from_tick, args.to_tick)
    ticks = rec["ticks"]
    keys = recording.KEYS

    yaw_episodes = []
    cur = []
    for i in range(1, len(ticks)):
        a, b = ticks[i - 1], ticks[i]
        if b["tick"] != a["tick"] + 1:
            if cur:
                yaw_episodes.append(cur)
                cur = []
            continue
        d = recording.wrap(b["yaw"] - a["yaw"])
        if abs(d) > 0.5:
            cur.append(round(abs(d), 2))
        elif cur:
            yaw_episodes.append(cur)
            cur = []
    if cur:
        yaw_episodes.append(cur)

    # Keep only episodes long enough to have a shape; single tick turns are the
    # tail of the distribution and are represented by the shortest episodes.
    yaw_episodes = [e for e in yaw_episodes if len(e) >= 2]

    def runs_and_gaps(bit):
        runs, gaps = [], []
        cur_run, gap, seen = 0, 0, False
        for t in ticks:
            if t["keys"] & bit:
                if seen and gap > 0:
                    gaps.append(gap)
                gap = 0
                cur_run += 1
                seen = True
            else:
                if cur_run:
                    runs.append(cur_run)
                    cur_run = 0
                gap += 1
        if cur_run:
            runs.append(cur_run)
        return runs, gaps

    w_runs, w_gaps = runs_and_gaps(keys["W"])
    s_runs, s_gaps = runs_and_gaps(keys["sneak"])

    def runs(bit):
        out, cur_run = [], 0
        for t in ticks:
            if t["keys"] & bit:
                cur_run += 1
            elif cur_run:
                out.append(cur_run)
                cur_run = 0
        if cur_run:
            out.append(cur_run)
        return out

    data = {
        "source": os.path.basename(args.csv),
        "yawEpisodes": yaw_episodes,
        "wRuns": w_runs,
        "wGaps": w_gaps,
        "aRuns": runs(keys["A"]),
        "dRuns": runs(keys["D"]),
        "sneakRuns": s_runs,
        "sneakGaps": s_gaps,
    }
    os.makedirs(os.path.dirname(os.path.abspath(args.out)), exist_ok=True)
    with open(args.out, "w", encoding="utf-8") as f:
        json.dump(data, f, separators=(",", ":"))
        f.write("\n")
    print(f"wrote {args.out}: {len(yaw_episodes)} yaw episodes, "
          f"W {len(w_runs)} runs / {len(w_gaps)} gaps, "
          f"A {len(data['aRuns'])} runs, D {len(data['dRuns'])} runs")


if __name__ == "__main__":
    main()
