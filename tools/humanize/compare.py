#!/usr/bin/env python3
"""Compare a bot recording against a human profile and gate on its rules.

Usage:
    python3 tools/humanize/compare.py <bot.csv> [--reference FILE] [--strict]

Prints one row per rule: the reference value, what the bot got, the allowed
range and PASS / FAIL / n/a (not measurable in this recording). Exits 1 if
anything failed. --strict counts n/a as a failure too.
"""

import argparse
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import recording

HERE = os.path.dirname(os.path.abspath(__file__))
DEFAULT_REF = os.path.join(HERE, "otto-reference.json")


def fmt(v):
    if v is None:
        return "-"
    if abs(v - round(v)) < 1e-9:
        return str(int(round(v)))
    return f"{v:.3f}".rstrip("0").rstrip(".")


def allowed_text(rule):
    lo, hi = rule.get("lo"), rule.get("hi")
    if lo is not None and hi is not None:
        return f"{fmt(lo)} to {fmt(hi)}"
    if lo is not None:
        return f">= {fmt(lo)}"
    if hi is not None:
        return f"<= {fmt(hi)}"
    return "any"


def verdict(val, rule):
    if val is None:
        return "n/a"
    lo, hi = rule.get("lo"), rule.get("hi")
    ok = (lo is None or val >= lo) and (hi is None or val <= hi)
    return "PASS" if ok else "FAIL"


def main():
    ap = argparse.ArgumentParser(description=__doc__)
    ap.add_argument("csv")
    ap.add_argument("--reference", default=DEFAULT_REF)
    ap.add_argument("--strict", action="store_true", help="treat n/a as FAIL")
    ap.add_argument("--from-tick", type=int)
    ap.add_argument("--to-tick", type=int)
    args = ap.parse_args()

    with open(args.reference, encoding="utf-8") as f:
        profile = json.load(f)
    ref_m = profile["metrics"]
    rules = profile["rules"]

    rec = recording.cut(recording.parse(args.csv), args.from_tick, args.to_tick)
    bot_m = recording.compute(rec)

    rows = []
    passed = failed = skipped = 0
    for path, rule in rules.items():
        r = recording.metric(ref_m, path)
        b = recording.metric(bot_m, path)
        v = verdict(b, rule)
        if v == "n/a" and args.strict:
            v = "FAIL"
        if v == "PASS":
            passed += 1
        elif v == "FAIL":
            failed += 1
        else:
            skipped += 1
        rows.append((path, fmt(r), fmt(b), allowed_text(rule), v))

    w0 = max(len("Metric"), max(len(r[0]) for r in rows))
    w1 = max(len("Ref"), max(len(r[1]) for r in rows))
    w2 = max(len("Bot"), max(len(r[2]) for r in rows))
    w3 = max(len("Allowed"), max(len(r[3]) for r in rows))

    print(f"Reference: {profile.get('label', '?')}  ({profile.get('source', '?')})")
    print(f"Bot run:   {os.path.basename(args.csv)}  ({bot_m['ticks']} ticks, {bot_m['blocks']} blocks, "
          f"{fmt(bot_m['blocks_per_minute'])} blocks/min)")
    print()
    print(f"{'Metric':<{w0}}  {'Ref':>{w1}}  {'Bot':>{w2}}  {'Allowed':<{w3}}  Verdict")
    print(f"{'-' * w0}  {'-' * w1}  {'-' * w2}  {'-' * w3}  {'-' * 6}")
    for path, r, b, a, v in rows:
        print(f"{path:<{w0}}  {r:>{w1}}  {b:>{w2}}  {a:<{w3}}  {v}")
    print()
    print(f"{passed} passed, {failed} failed, {skipped} not measurable")
    if args.strict and skipped:
        print(f"(strict: {skipped} not measurable counted as failed)")
    sys.exit(1 if failed else 0)


if __name__ == "__main__":
    main()
