#!/usr/bin/env python3
"""Reproducible Alibaba 2018 SAMOGA algorithm comparison."""

import argparse
import csv
import json
import re
import subprocess
import sys
from pathlib import Path
from statistics import mean, stdev

PROJECT = Path(__file__).resolve().parents[1]
ROOT = PROJECT.parent
JAR = PROJECT / "target/samoga-framework-1.0.0.jar"
DATASET = ROOT.parent / "datasets/alibaba-2018/batch_task.csv"

ALGORITHMS = ("shade", "fixed", "adaptive")


def run_experiment(algorithm, seed, args, output_root):
    folder = output_root / algorithm / f"seed-{seed}"
    folder.mkdir(parents=True, exist_ok=False)

    command = [
        "java", "-cp", str(JAR),
        "com.samoga.SamogaRunner",
        "--mode", "alibaba",
        "--file", str(DATASET),
        "--tasks", str(args.tasks),
        "--vms", str(args.vms),
        "--gen", str(args.generations),
        "--pop", str(args.population),
        "--budget", str(args.budget),
        "--algorithm", algorithm,
        "--makespan-weight", str(args.makespan_weight),
        "--disable-convergence", "true",
        "--sample-seed", str(args.sample_seed),
        "--seed", str(seed),
        "--output", str(folder),
    ]

    result = subprocess.run(
        command,
        cwd=PROJECT,
        text=True,
        stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT,
    )

    (folder / "console.log").write_text(result.stdout)

    if result.returncode != 0:
        raise RuntimeError(
            f"{algorithm}, seed {seed} failed. "
            f"See {folder / 'console.log'}"
        )

    summaries = list(folder.glob("summary_*.txt"))
    convergence = list(folder.glob("convergence_*.csv"))

    if len(summaries) != 1 or len(convergence) != 1:
        raise RuntimeError(
            f"Unexpected output files for {algorithm}, seed {seed}"
        )

    summary = summaries[0].read_text()

    match = re.search(
        r"Best Fitness \(composite\):\s*([0-9.eE+-]+)",
        summary,
    )
    if not match:
        raise RuntimeError("Best fitness missing from summary")

    fitness = float(match.group(1))

    with convergence[0].open(newline="") as f:
        rows = list(csv.DictReader(f))

    if not rows:
        raise RuntimeError("Empty convergence CSV")

    last = rows[-1]

    if abs(float(last["bestFitness"]) - fitness) > 1e-6:
        raise RuntimeError("Convergence fitness differs from summary")

    evaluations = re.search(
        r"Objective evaluations used:\s*(\d+)\s*/\s*(\d+)",
        result.stdout,
    )
    if not evaluations:
        raise RuntimeError("Evaluation count missing from console")

    used, limit = map(int, evaluations.groups())
    if limit != args.budget or not (args.population <= used <= args.budget):
        raise RuntimeError(
            f"Invalid evaluation count: {used}/{limit}"
        )

    rsi_match = re.search(r"RSI=([0-9.]+)", summary)
    if not rsi_match:
        raise RuntimeError("RSI missing from summary")

    return {
        "algorithm": algorithm,
        "seed": seed,
        "fitness": fitness,
        "makespan": float(last["makespan"]),
        "ram_cv": float(last["ramImbalance"]),
        "storage_cv": float(last["storageImbalance"]),
        "bandwidth_cv": float(last["bwImbalance"]),
        "fairness_penalty": float(last["fairnessPenalty"]),
        "rsi": float(rsi_match.group(1)),
        "evaluations": used,
    }


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--seeds", type=int, default=3)
    parser.add_argument("--start-seed", type=int, default=1)
    parser.add_argument("--tasks", type=int, default=100)
    parser.add_argument("--vms", type=int, default=10)
    parser.add_argument("--generations", type=int, default=30)
    parser.add_argument("--population", type=int, default=20)
    parser.add_argument("--budget", type=int, default=200)
    parser.add_argument("--sample-seed", type=int, default=2026)
    parser.add_argument(
        "--makespan-weight", type=float, required=True,
        choices=(0.30, 0.40, 0.50),
    )
    parser.add_argument(
        "--output",
        default=str(ROOT / "experiments/alibaba-multiseed"),
    )
    args = parser.parse_args()

    if args.seeds < 1:
        parser.error("--seeds must be positive")
    if args.start_seed < 1:
        parser.error("--start-seed must be positive")
    if args.budget < args.population:
        parser.error("--budget must be >= --population")

    if not JAR.is_file():
        sys.exit(f"Missing JAR: {JAR}")
    if not DATASET.is_file():
        sys.exit(f"Missing dataset: {DATASET}")

    output_root = (
        Path(args.output).resolve()
        / f"makespan-{int(args.makespan_weight * 100)}"
    )

    if output_root.exists():
        sys.exit(
            f"Output directory already exists: {output_root}\n"
            "Choose a new --output path to preserve previous experiments."
        )

    output_root.mkdir(parents=True)

    config = vars(args).copy()
    config["dataset"] = str(DATASET)
    config["jar"] = str(JAR)
    config["algorithms"] = list(ALGORITHMS)
    config["ga_seeds"] = list(range(args.start_seed, args.start_seed + args.seeds))

    (output_root / "experiment_config.json").write_text(
        json.dumps(config, indent=2) + "\n"
    )

    results = []

    for seed in range(args.start_seed, args.start_seed + args.seeds):
        for algorithm in ALGORITHMS:
            print(
                f"Running {algorithm.upper()}, seed {seed}...",
                flush=True,
            )

            row = run_experiment(
                algorithm, seed, args, output_root
            )
            results.append(row)

            checkpoint = output_root / "results_checkpoint.csv"
            with checkpoint.open("w", newline="") as f:
                writer = csv.DictWriter(
                    f, fieldnames=list(results[0])
                )
                writer.writeheader()
                writer.writerows(results)

            print(
                f"  Fitness={row['fitness']:.8f}, "
                f"RSI={row['rsi']:.4f}",
                flush=True,
            )

    columns = list(results[0])

    with (output_root / "results.csv").open(
        "w", newline=""
    ) as f:
        writer = csv.DictWriter(f, fieldnames=columns)
        writer.writeheader()
        writer.writerows(results)

    metrics = [
        "fitness", "makespan", "ram_cv", "storage_cv",
        "bandwidth_cv", "fairness_penalty", "rsi",
    ]

    with (output_root / "aggregate.csv").open(
        "w", newline=""
    ) as f:
        writer = csv.writer(f)
        writer.writerow(["algorithm", "metric", "mean", "std", "n"])

        for algorithm in ALGORITHMS:
            subset = [
                row for row in results
                if row["algorithm"] == algorithm
            ]

            for metric in metrics:
                values = [row[metric] for row in subset]
                writer.writerow([
                    algorithm,
                    metric,
                    f"{mean(values):.8f}",
                    f"{stdev(values):.8f}"
                    if len(values) > 1 else "NA",
                    len(values),
                ])

    print("\nSUCCESS: Experiments completed.")
    print("Results:", output_root / "results.csv")
    print("Aggregate:", output_root / "aggregate.csv")


if __name__ == "__main__":
    main()
