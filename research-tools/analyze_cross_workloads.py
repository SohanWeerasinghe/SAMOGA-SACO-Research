import csv
import itertools
import math
import statistics
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
OUT = ROOT / "experiments" / "cross-workload-analysis-v1"

FILES = {
    "baseline": (
        "multiseed-30t-10vm-30seeds",
        601,
    ),
    "cpu-intensive": (
        "cpu-intensive-30t-10vm-30seeds",
        701,
    ),
    "memory-intensive": (
        "memory-intensive-30t-10vm-30seeds",
        801,
    ),
    "mixed-contention": (
        "mixed-contention-50t-10vm-30seeds",
        901,
    ),
}

ALGORITHMS = ["SHADE", "FIXED", "FITNESS_ADAPTIVE"]
METRICS = ["fitness", "makespan"]

def mean_ci(values):
    n = len(values)
    mean = statistics.mean(values)
    sd = statistics.stdev(values)
    se = sd / math.sqrt(n)
    return mean, sd, mean - 2.04523 * se, mean + 2.04523 * se

def paired_test(left, right):
    differences = [a - b for a, b in zip(left, right)]
    mean, sd, low, high = mean_ci(differences)
    t = mean / (sd / math.sqrt(len(differences))) if sd else (
        0.0 if mean == 0 else math.inf
    )
    dz = mean / sd if sd else (
        0.0 if mean == 0 else math.inf
    )
    return {
        "meanDifference": mean,
        "sdDifference": sd,
        "tStatistic": t,
        "cohensDz": dz,
        "ci95Low": low,
        "ci95High": high,
    }

def load_data():
    data = {}
    for scenario, (folder, seed_start) in FILES.items():
        path = ROOT / "experiments" / folder / "results-90runs.csv"
        if not path.exists():
            raise SystemExit(f"STOP: Missing {path}")

        with path.open(newline="", encoding="utf-8-sig") as f:
            rows = list(csv.DictReader(f))

        expected = {
            (seed, algorithm)
            for seed in range(seed_start, seed_start + 30)
            for algorithm in ALGORITHMS
        }
        actual = {
            (int(r["seed"]), r["algorithm"])
            for r in rows
        }

        if len(rows) != 90 or actual != expected:
            raise SystemExit(f"STOP: Invalid seed coverage: {scenario}")

        if len({r["jobId"] for r in rows}) != 90:
            raise SystemExit(f"STOP: Duplicate job IDs: {scenario}")

        parsed = {}
        for r in rows:
            key = (int(r["seed"]), r["algorithm"])
            parsed[key] = {
                metric: float(r[metric])
                for metric in METRICS
            }
            if not all(
                math.isfinite(value)
                for value in parsed[key].values()
            ):
                raise SystemExit(f"STOP: Nonfinite metric: {scenario}")

        data[scenario] = parsed
        print(f"PASS {scenario}: 90 runs, 30 paired seeds")

    return data

def write_csv(path, rows):
    if path.exists():
        raise SystemExit(f"STOP: Refusing overwrite: {path}")
    if not rows:
        raise SystemExit("STOP: Empty analysis output")
    with path.open("w", newline="", encoding="utf-8") as f:
        writer = csv.DictWriter(
            f,
            fieldnames=list(rows[0]),
            lineterminator="\n",
        )
        writer.writeheader()
        writer.writerows(rows)

def main():
    data = load_data()
    summaries = []
    comparisons = []

    for scenario, (_, seed_start) in FILES.items():
        seeds = list(range(seed_start, seed_start + 30))
        for metric in METRICS:
            for algorithm in ALGORITHMS:
                values = [
                    data[scenario][(seed, algorithm)][metric]
                    for seed in seeds
                ]
                mean, sd, low, high = mean_ci(values)
                summaries.append({
                    "scenario": scenario,
                    "metric": metric,
                    "algorithm": algorithm,
                    "n": len(values),
                    "mean": mean,
                    "median": statistics.median(values),
                    "sd": sd,
                    "min": min(values),
                    "max": max(values),
                    "ci95Low": low,
                    "ci95High": high,
                })

            for a, b in itertools.combinations(ALGORITHMS, 2):
                left = [
                    data[scenario][(seed, a)][metric]
                    for seed in seeds
                ]
                right = [
                    data[scenario][(seed, b)][metric]
                    for seed in seeds
                ]
                comparisons.append({
                    "scenario": scenario,
                    "metric": metric,
                    "algorithmA": a,
                    "algorithmB": b,
                    "n": 30,
                    **paired_test(left, right),
                })

    OUT.mkdir(parents=True, exist_ok=True)
    write_csv(OUT / "descriptive-statistics.csv", summaries)
    write_csv(OUT / "paired-effect-sizes.csv", comparisons)

    print("SUCCESS: Analysis files generated")
    print(OUT / "descriptive-statistics.csv")
    print(OUT / "paired-effect-sizes.csv")
    print("NOTE: p-values and Holm correction not yet implemented.")

if __name__ == "__main__":
    main()
