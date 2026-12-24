# Humanize tools, phase 0

Offline analysis for the Auto Mine humanization plan. No build step, plain
Python 3, no packages.

- `recording.py` parses a MineRecorder CSV and computes the metrics.
- `extract.py` writes a profile JSON (metrics plus pass/fail rules) from a
  recording.
- `compare.py` scores any recording against a profile. Exit 1 if a rule fails.
- `otto-reference.json` is the profile made from Otto's recording
  `mining-2026-12-20-122728.csv`.

## Extract the reference profile

```
python3 tools/humanize/extract.py run/cellescanner-optagelser/mining-2026-12-20-122728.csv \
    --label "Otto 122728" --out tools/humanize/otto-reference.json
```

The tolerances in `extract.py` are bands around the reference numbers. Change
them there, not in the JSON, then extract again.

## Compare a bot run

```
python3 tools/humanize/compare.py run/cellescanner-optagelser/mining-2026-12-20-125904.csv
```

`--strict` counts "n/a" (a metric the recording could not measure) as failed.
Until phase 3 makes the bot press the attack key, the dig and sneak metrics
show n/a on bot runs.

## Record a new bot run

```
CELLE_PRACTICE=bot CELLE_PRACTICE_SECONDS=240 ./gradlew gameTest
```

The newest `mining-*.csv` in `run/cellescanner-optagelser/` is the run to
compare. Run game tests one at a time and not during a build.
