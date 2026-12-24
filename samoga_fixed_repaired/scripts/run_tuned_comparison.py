#!/usr/bin/env python3
"""Repeat the equal-tuning comparison in results/equal-tuning.

1. Tuning: 6 settings per GA mode on sample 2027, seeds 101 to 110. The setting
   with the lowest mean fitness is chosen for each mode.
2. Test: the chosen and default settings on sample 2026 (--test-sample), seeds 1 to 30.
   --all-settings also runs the settings that were not chosen.
3. Baselines: Round-Robin and Min-Min on the test sample.

--tasks sets the workload size and --formula the objective. "main" is the formula
of the published results, "proposal" is 50% makespan and 12.5% for the balance of
each resource. Use --workers 1 when the computing times matter.

Example:
  python3 scripts/run_tuned_comparison.py --dataset /path/to/batch_task.csv \\
      --output ../results/my-tuned-rerun

Writes tuning_summary.csv, results.csv, paired_tests.csv and baselines.csv into
--output and refuses to overwrite an existing folder.
"""

import argparse
import csv
import re
import subprocess
import sys
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path
from statistics import mean, stdev

import run_comparison as base

SETTINGS = {
    "fixed": {f"fixed_mr{m}": ["--mr", str(m)]
              for m in (0.001, 0.002, 0.005, 0.01, 0.02, 0.05)},
    "shade": {f"shade_h{h}_s{s}": ["--shade-memory", str(h), "--shade-mr-spread", str(s)]
              for h in (10, 20) for s in (0.01, 0.03, 0.1)},
    "adaptive": {f"adaptive_f{f}": ["--adaptive-mr-factor", str(f)]
                 for f in (0.05, 0.1, 0.2, 0.5, 1.0, 2.0)},
}
DEFAULTS = {"fixed": "fixed_mr0.05", "shade": "shade_h10_s0.1", "adaptive": "adaptive_f1.0"}
TUNING_SAMPLE = 2027


def run_batch(names, seeds, sample_seed, args, folder):
    """Run every named setting on every seed. Returns the rows in order."""
    args.sample_seed = sample_seed
    cache = args.samples / f"sample-{sample_seed}.csv"
    jobs = [(mode, name, seed) for mode in SETTINGS for name in SETTINGS[mode]
            if name in names for seed in seeds]

    def run(job):
        mode, name, seed = job
        return base.run_one(mode, seed, args, folder, cache, SETTINGS[mode][name], name)

    # The first run creates the sample file; the rest reuse it in parallel.
    rows = [run(jobs[0])]
    with ThreadPoolExecutor(max_workers=max(1, args.workers)) as pool:
        rows += list(pool.map(run, jobs[1:]))
    return rows


def run_baseline(name, args):
    command = [
        "java", "-cp", str(base.JAR), "com.samoga.SamogaRunner",
        "--mode", "alibaba", "--file", str(args.dataset),
        "--tasks", str(args.tasks), "--vms", str(args.vms),
        "--sample-seed", str(args.test_sample), "--resource-seed", str(args.resource_seed),
        "--task-cache", str(args.samples / f"sample-{args.test_sample}.csv"),
        "--formula", args.formula, "--baseline", name,
    ]
    out = subprocess.run(command, cwd=base.PROJECT, text=True, check=True,
                         stdout=subprocess.PIPE).stdout
    if int(re.search(r"Capacity violations in final schedule:\s*(\d+)", out).group(1)):
        raise RuntimeError(f"Capacity violated by {name}")
    values = re.search(r"BASELINE,\w+,(.+)", out).group(1).split(",")
    return dict(zip(("algorithm",) + base.METRICS[:-1], [name] + values))


def compare(rows, pairs, label):
    by = {(r["algorithm"], r["seed"]): r for r in rows}
    seeds = sorted({r["seed"] for r in rows})
    out = []
    for metric in base.METRICS + ("optimization_seconds",):
        block = []
        for a, b in pairs:
            va = [by[(a, s)][metric] for s in seeds]
            vb = [by[(b, s)][metric] for s in seeds]
            diffs = [x - y for x, y in zip(va, vb)]
            sign = -1 if metric == "rsi" else 1  # RSI: higher is better
            t, p_t = base.paired_t(diffs)
            w_plus, p_w = base.wilcoxon_signed_rank(diffs)
            block.append({
                "analysis": label, "metric": metric, "a": a, "b": b, "n": len(diffs),
                "mean_a": mean(va), "mean_b": mean(vb), "mean_diff_a_minus_b": mean(diffs),
                "ci95_low": base.confidence_interval(diffs)[0],
                "ci95_high": base.confidence_interval(diffs)[1],
                "effect_size_dz": base.effect_size(diffs),
                "a_better_seeds": sum(sign * d < 0 for d in diffs),
                "b_better_seeds": sum(sign * d > 0 for d in diffs),
                "ties": sum(d == 0 for d in diffs),
                "t": t, "p_t": p_t, "wilcoxon_w_plus": w_plus, "p_wilcoxon": p_w})
        for key in ("p_t", "p_wilcoxon"):
            for row, value in zip(block, base.holm([r[key] for r in block])):
                row[key + "_holm"] = value
        out += block
    return out


def write_rows(path, rows):
    with path.open("w", newline="") as f:
        w = csv.DictWriter(f, fieldnames=list(rows[0]))
        w.writeheader()
        w.writerows(rows)


def main():
    p = argparse.ArgumentParser(description="Repeat the equal-tuning comparison.")
    p.add_argument("--dataset", type=Path, default=base.DATASET,
                   help="path to Alibaba 2018 batch_task.csv")
    p.add_argument("--output", required=True)
    p.add_argument("--tasks", type=int, default=1000)
    p.add_argument("--test-sample", type=int, default=2026)
    p.add_argument("--formula", choices=("main", "proposal"), default="main")
    p.add_argument("--workers", type=int, default=4)
    p.add_argument("--all-settings", action="store_true",
                   help="also test the settings that were not chosen")
    p.add_argument("--samples", type=Path,
                   help="folder for the sampled task files (default: inside --output)")
    args = p.parse_args()
    if args.test_sample == TUNING_SAMPLE:
        sys.exit("The test sample must differ from the tuning sample")
    if not base.JAR.is_file(): sys.exit(f"Missing JAR: {base.JAR}")
    if not args.dataset.is_file(): sys.exit(f"Missing dataset: {args.dataset}")
    output = Path(args.output).resolve()
    if output.exists(): sys.exit(f"Output directory already exists: {output}")
    output.mkdir(parents=True)
    args.dataset = args.dataset.resolve()
    args.samples = (args.samples or output / "samples").resolve()
    args.samples.mkdir(parents=True, exist_ok=True)
    vars(args).update(vms=10, generations=650, population=20, budget=10000,
                      vm_profile="heterogeneous", capacity="true", fairness_aging="true",
                      resource_model="lognormal", resource_seed=2026)

    every = [name for mode in SETTINGS for name in SETTINGS[mode]]
    print("Tuning...", flush=True)
    rows = run_batch(every, range(101, 111), TUNING_SAMPLE, args, output / "tuning")
    fitness = {n: [r["fitness"] for r in rows if r["algorithm"] == n] for n in every}
    chosen = {mode: min(SETTINGS[mode], key=lambda n: mean(fitness[n])) for mode in SETTINGS}
    write_rows(output / "tuning_summary.csv", [
        {"mode": mode, "setting": n, "mean_fitness": f"{mean(fitness[n]):.8f}",
         "std_fitness": f"{stdev(fitness[n]):.8f}",
         "chosen": "yes" if chosen[mode] == n else ""}
        for mode in SETTINGS for n in SETTINGS[mode]])
    print("Chosen:", ", ".join(chosen.values()), flush=True)

    print("Testing...", flush=True)
    names = every if args.all_settings else set(chosen.values()) | set(DEFAULTS.values())
    rows = run_batch(names, range(1, 31), args.test_sample, args, output / "test")

    def role(name):
        return ("tuned" if name in chosen.values()
                else "default" if name in DEFAULTS.values() else "other")
    write_rows(output / "results.csv", [{"role": role(r["algorithm"]), **r} for r in rows])

    def pairs(names):
        return [(names["shade"], names["fixed"]), (names["shade"], names["adaptive"]),
                (names["fixed"], names["adaptive"])]
    tests = compare(rows, pairs(chosen), "primary: tuned vs tuned")
    tests += compare(rows, pairs(DEFAULTS), "secondary: defaults vs defaults")
    changed = [(chosen[m], DEFAULTS[m]) for m in SETTINGS if chosen[m] != DEFAULTS[m]]
    if changed:
        tests += compare(rows, changed, "secondary: tuned vs own default")
    write_rows(output / "paired_tests.csv", tests)
    write_rows(output / "baselines.csv", [run_baseline(b, args) for b in ("rr", "minmin")])

    for r in tests:
        if r["analysis"].startswith("primary") and r["metric"] == "fitness":
            print(f"{r['a']} {r['mean_a']:.4f} vs {r['b']} {r['mean_b']:.4f}: "
                  f"{r['a_better_seeds']}-{r['b_better_seeds']} seeds, "
                  f"Holm p = {r['p_t_holm']:.3f} (t-test), {r['p_wilcoxon_holm']:.3f} (Wilcoxon)")
    print("\nSUCCESS:", output)


if __name__ == "__main__":
    main()
