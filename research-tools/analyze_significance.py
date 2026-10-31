import csv
import math
from collections import defaultdict
from pathlib import Path

try:
    from scipy.stats import t as student_t
except ImportError:
    raise SystemExit(
        "STOP: scipy missing. Install using: python3 -m pip install scipy"
    )

ROOT = Path(__file__).resolve().parent.parent
BASE = ROOT / "experiments/cross-workload-analysis-v1"
SOURCE = BASE / "paired-effect-sizes.csv"
OUTPUT = BASE / "paired-significance-holm.csv"

if not SOURCE.is_file():
    raise SystemExit("STOP: Run analyze_cross_workloads.py first.")

if OUTPUT.exists():
    raise SystemExit("STOP: Output exists. Refusing overwrite.")

with SOURCE.open(newline="", encoding="utf-8") as f:
    rows = list(csv.DictReader(f))

if len(rows) != 24:
    raise SystemExit(f"STOP: Expected 24 comparisons, got {len(rows)}.")

groups = defaultdict(list)

for row in rows:
    n = int(row["n"])
    t = float(row["tStatistic"])
    mean_diff = float(row["meanDifference"])

    if n != 30 or math.isnan(t) or not math.isfinite(mean_diff):
        raise SystemExit("STOP: Invalid paired comparison.")

    p = float(2 * student_t.sf(abs(t), df=n - 1))

    row["pRaw"] = p
    row["significantRaw05"] = p < 0.05

    groups[(row["scenario"], row["metric"])].append(row)

for group, comparisons in groups.items():
    if len(comparisons) != 3:
        raise SystemExit(f"STOP: Expected 3 comparisons for {group}")

    ordered = sorted(comparisons, key=lambda r: r["pRaw"])
    previous = 0.0

    for rank, row in enumerate(ordered):
        adjusted = min(
            1.0,
            max(previous, (len(ordered) - rank) * row["pRaw"])
        )
        row["pHolm"] = adjusted
        row["significantHolm05"] = adjusted < 0.05
        previous = adjusted

with OUTPUT.open("w", newline="", encoding="utf-8") as f:
    writer = csv.DictWriter(
        f,
        fieldnames=list(rows[0]),
        lineterminator="\n",
    )
    writer.writeheader()
    writer.writerows(rows)

print("SUCCESS: 24 paired comparisons analyzed")
print("Holm correction: 3 comparisons per scenario and metric")
print()

for row in rows:
    if row["significantHolm05"]:
        print(
            "SIGNIFICANT:",
            row["scenario"],
            row["metric"],
            row["algorithmA"],
            "vs",
            row["algorithmB"],
            "adjusted p =",
            round(row["pHolm"], 6),
        )

print()
print("OUTPUT:", OUTPUT)
