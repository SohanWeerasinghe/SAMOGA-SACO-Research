#!/usr/bin/env python3
"""Alibaba 2018 comparison of SHADE, fixed and fitness-adaptive GA with
per-offspring SHADE sampling, a fairness step that never worsens the best result, and
optional four-resource capacity limits on mixed VM types.

Every run uses the same evaluation budget with convergence stopping disabled,
so all three algorithms get exactly --budget objective evaluations. The GA
seed controls the run; the Alibaba sample seed controls which tasks are used.

Example (small test):
  python3 scripts/run_comparison.py --tasks 100 --seeds 3 \
      --budget 2000 --generations 200 --vm-profile heterogeneous \
      --output ../experiments/small-test

Writes results.csv, aggregate.csv and paired_tests.csv into --output and
refuses to overwrite an existing folder.
"""

import argparse
import csv
import json
import math
import re
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from statistics import mean, median, stdev

PROJECT = Path(__file__).resolve().parents[1]
ROOT = PROJECT.parent
JAR = PROJECT / "target/samoga-framework-1.0.0.jar"
DATASET = ROOT / "datasets/alibaba-2018/batch_task.csv"  # default; override with --dataset

ALGORITHMS = ("shade", "fixed", "adaptive")
METRICS = ("fitness", "makespan", "ram_cv", "storage_cv",
           "bandwidth_cv", "fairness_penalty", "rsi")


def run_one(algorithm, seed, args, output_root, cache, extra=(), name=None):
    """Run one GA. extra adds runner options; name labels the setting."""
    name = name or algorithm
    folder = output_root / name / f"seed-{seed}"
    folder.mkdir(parents=True, exist_ok=False)
    command = [
        "java", "-cp", str(JAR), "com.samoga.SamogaRunner",
        "--mode", "alibaba", "--file", str(args.dataset),
        "--tasks", str(args.tasks), "--vms", str(args.vms),
        "--gen", str(args.generations), "--pop", str(args.population),
        "--budget", str(args.budget), "--algorithm", algorithm,
        "--disable-convergence", "true",
        "--sample-seed", str(args.sample_seed), "--seed", str(seed),
        "--vm-profile", args.vm_profile, "--capacity", args.capacity,
        "--fairness-aging", args.fairness_aging,
        "--resource-model", args.resource_model,
        "--resource-seed", str(args.resource_seed),
        "--task-cache", str(cache), "--output", str(folder), *extra,
    ]
    result = subprocess.run(command, cwd=PROJECT, text=True,
                            stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
    (folder / "console.log").write_text(result.stdout)
    if result.returncode != 0:
        raise RuntimeError(f"{algorithm} seed {seed} failed; see {folder}/console.log")

    summary = next(folder.glob("summary_*.txt")).read_text()
    fitness = float(re.search(r"Best Fitness \(composite\):\s*([0-9.eE+-]+)", summary).group(1))
    with next(folder.glob("convergence_*.csv")).open(newline="") as f:
        last = list(csv.DictReader(f))[-1]
    if abs(float(last["bestFitness"]) - fitness) > 1e-6:
        raise RuntimeError("Convergence fitness differs from summary")

    used, limit = map(int, re.search(
        r"Objective evaluations used:\s*(\d+)\s*/\s*(\d+)", result.stdout).groups())
    if used != args.budget or limit != args.budget:
        raise RuntimeError(f"Unequal budget for {algorithm} seed {seed}: {used}/{limit}")

    violations = re.search(r"Capacity violations in final schedule:\s*(\d+)", result.stdout)
    violations = int(violations.group(1)) if violations else -1
    if violations > 0:
        raise RuntimeError(f"Capacity violated in {algorithm} seed {seed}")
    fair = re.search(r"Fairness-aging candidates:\s*(\d+) evaluated,\s*(\d+) accepted",
                     result.stdout)

    return {
        "algorithm": name, "seed": seed, "fitness": fitness,
        "makespan": float(last["makespan"]),
        "ram_cv": float(last["ramImbalance"]),
        "storage_cv": float(last["storageImbalance"]),
        "bandwidth_cv": float(last["bwImbalance"]),
        "fairness_penalty": float(last["fairnessPenalty"]),
        "rsi": float(re.search(r"RSI=([0-9.]+)", summary).group(1)),
        "evaluations": used,
        "capacity_violations": violations,
        "fairness_evaluations": int(fair.group(1)),
        "fairness_accepted": int(fair.group(2)),
    }


# ---------------------------------------------------------------------------
# Statistics (pure Python, no scipy needed)
# ---------------------------------------------------------------------------

def _betacf(a, b, x):
    """Continued fraction for the regularized incomplete beta (Numerical Recipes)."""
    tiny = 1e-300
    qab, qap, qam = a + b, a + 1.0, a - 1.0
    c, d = 1.0, 1.0 - qab * x / qap
    d = 1.0 / (d if abs(d) > tiny else tiny)
    h = d
    for m in range(1, 300):
        m2 = 2 * m
        aa = m * (b - m) * x / ((qam + m2) * (a + m2))
        d = 1.0 + aa * d; d = 1.0 / (d if abs(d) > tiny else tiny)
        c = 1.0 + aa / c; c = c if abs(c) > tiny else tiny
        h *= d * c
        aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2))
        d = 1.0 + aa * d; d = 1.0 / (d if abs(d) > tiny else tiny)
        c = 1.0 + aa / c; c = c if abs(c) > tiny else tiny
        delta = d * c
        h *= delta
        if abs(delta - 1.0) < 1e-15:
            break
    return h


def _betainc(a, b, x):
    if x <= 0: return 0.0
    if x >= 1: return 1.0
    lbeta = math.lgamma(a + b) - math.lgamma(a) - math.lgamma(b)
    front = math.exp(lbeta + a * math.log(x) + b * math.log(1 - x))
    if x < (a + 1) / (a + b + 2):
        return front * _betacf(a, b, x) / a
    return 1.0 - front * _betacf(b, a, 1 - x) / b


def paired_t(diffs):
    n = len(diffs)
    sd = stdev(diffs)
    if sd == 0:
        return float("nan"), 1.0
    t = mean(diffs) / (sd / math.sqrt(n))
    df = n - 1
    p = _betainc(df / 2.0, 0.5, df / (df + t * t))
    return t, p


def wilcoxon_signed_rank(diffs):
    """Two-sided p. Exact when there are no ties or zeros, else normal approximation."""
    d = [x for x in diffs if x != 0]
    n = len(d)
    if n == 0:
        return float("nan"), 1.0
    order = sorted(range(n), key=lambda i: abs(d[i]))
    ranks = [0.0] * n
    i = 0
    ties = False
    while i < n:
        j = i
        while j + 1 < n and abs(d[order[j + 1]]) == abs(d[order[i]]):
            j += 1
        if j > i:
            ties = True
        for k in range(i, j + 1):
            ranks[order[k]] = (i + j) / 2.0 + 1
        i = j + 1
    w_plus = sum(r for r, x in zip(ranks, d) if x > 0)
    if not ties and len(d) == len(diffs) and n <= 60:
        total = n * (n + 1) // 2
        counts = [0] * (total + 1)
        counts[0] = 1
        for r in range(1, n + 1):
            for s in range(total, r - 1, -1):
                counts[s] += counts[s - r]
        w = int(round(min(w_plus, total - w_plus)))
        p = 2 * sum(counts[: w + 1]) / 2 ** n
        return w_plus, min(1.0, p)
    mu = n * (n + 1) / 4
    sigma = math.sqrt(n * (n + 1) * (2 * n + 1) / 24)
    z = (w_plus - mu) / sigma
    return w_plus, math.erfc(abs(z) / math.sqrt(2))


def holm(pvalues):
    order = sorted(range(len(pvalues)), key=lambda i: pvalues[i])
    adjusted = [0.0] * len(pvalues)
    previous = 0.0
    for rank, i in enumerate(order):
        value = min(1.0, max(previous, (len(pvalues) - rank) * pvalues[i]))
        adjusted[i] = value
        previous = value
    return adjusted


def write_statistics(results, output_root):
    by = {(r["algorithm"], r["seed"]): r for r in results}
    seeds = sorted({r["seed"] for r in results})

    with (output_root / "aggregate.csv").open("w", newline="") as f:
        w = csv.writer(f)
        w.writerow(["algorithm", "metric", "mean", "std", "median", "n"])
        for alg in ALGORITHMS:
            for metric in METRICS + ("fairness_evaluations",):
                values = [by[(alg, s)][metric] for s in seeds]
                w.writerow([alg, metric, f"{mean(values):.8f}",
                            f"{stdev(values):.8f}" if len(values) > 1 else "NA",
                            f"{median(values):.8f}", len(values)])

    pairs = [("shade", "fixed"), ("shade", "adaptive"), ("fixed", "adaptive")]
    rows = []
    if len(seeds) >= 3:
        for metric in METRICS:
            block = []
            for a, b in pairs:
                diffs = [by[(a, s)][metric] - by[(b, s)][metric] for s in seeds]
                t, pt = paired_t(diffs)
                wplus, pw = wilcoxon_signed_rank(diffs)
                wins = sum(1 for x in diffs if x < 0)
                block.append({"metric": metric, "a": a, "b": b, "n": len(diffs),
                              "mean_diff_a_minus_b": mean(diffs),
                              "a_better_seeds": wins,
                              "t": t, "p_t": pt, "wilcoxon_w_plus": wplus,
                              "p_wilcoxon": pw})
            for key in ("p_t", "p_wilcoxon"):
                adj = holm([r[key] for r in block])
                for r, v in zip(block, adj):
                    r[key + "_holm"] = v
            rows.extend(block)
        with (output_root / "paired_tests.csv").open("w", newline="") as f:
            w = csv.DictWriter(f, fieldnames=list(rows[0]))
            w.writeheader()
            w.writerows(rows)
    return rows


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--seeds", type=int, default=3)
    p.add_argument("--start-seed", type=int, default=1)
    p.add_argument("--tasks", type=int, default=100)
    p.add_argument("--vms", type=int, default=10)
    p.add_argument("--generations", type=int, default=650)
    p.add_argument("--population", type=int, default=20)
    p.add_argument("--budget", type=int, default=10000)
    p.add_argument("--sample-seed", type=int, default=2026)
    p.add_argument("--vm-profile", choices=("heterogeneous", "legacy"), default="heterogeneous")
    p.add_argument("--capacity", choices=("true", "false"), default=None)
    p.add_argument("--fairness-aging", choices=("true", "false"), default="true")
    p.add_argument("--resource-model", choices=("lognormal", "proxy"), default="lognormal")
    p.add_argument("--resource-seed", type=int, default=2026)
    p.add_argument("--workers", type=int, default=4)
    p.add_argument("--dataset", type=Path, default=DATASET,
                   help="path to Alibaba 2018 batch_task.csv")
    p.add_argument("--output", required=True)
    args = p.parse_args()
    if args.capacity is None:
        args.capacity = "true" if args.vm_profile == "heterogeneous" else "false"

    if not JAR.is_file(): sys.exit(f"Missing JAR: {JAR}")
    if not args.dataset.is_file(): sys.exit(f"Missing dataset: {args.dataset}")
    output_root = Path(args.output).resolve()
    if output_root.exists():
        sys.exit(f"Output directory already exists: {output_root}")
    output_root.mkdir(parents=True)

    git = subprocess.run(["git", "rev-parse", "HEAD"], cwd=PROJECT,
                         text=True, stdout=subprocess.PIPE).stdout.strip()
    dirty = subprocess.run(["git", "status", "--porcelain", "src"], cwd=PROJECT,
                           text=True, stdout=subprocess.PIPE).stdout.strip() != ""
    config = vars(args).copy()
    config.update(dataset=str(args.dataset), jar=str(JAR), algorithms=list(ALGORITHMS),
                  ga_seeds=list(range(args.start_seed, args.start_seed + args.seeds)),
                  convergence_stopping="disabled", git_commit=git,
                  uncommitted_source_changes=dirty)
    (output_root / "experiment_config.json").write_text(json.dumps(config, indent=2) + "\n")

    cache = output_root / f"alibaba_sample_{args.tasks}tasks_seed{args.sample_seed}.csv"
    jobs = [(alg, s) for s in config["ga_seeds"] for alg in ALGORITHMS]
    # First run builds the task cache; the rest reuse it in parallel.
    results = [run_one(*jobs[0], args, output_root, cache)]
    print(f"{jobs[0][0]} seed {jobs[0][1]}: fitness={results[0]['fitness']:.6f}", flush=True)
    with ThreadPoolExecutor(max_workers=max(1, args.workers)) as pool:
        futures = [(job, pool.submit(run_one, *job, args, output_root, cache)) for job in jobs[1:]]
        for (alg, s), fut in futures:
            row = fut.result()
            results.append(row)
            print(f"{alg} seed {s}: fitness={row['fitness']:.6f}", flush=True)

    results.sort(key=lambda r: (ALGORITHMS.index(r["algorithm"]), r["seed"]))
    with (output_root / "results.csv").open("w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(results[0]))
        w.writeheader()
        w.writerows(results)
    write_statistics(results, output_root)
    print("\nSUCCESS:", output_root)


if __name__ == "__main__":
    main()
