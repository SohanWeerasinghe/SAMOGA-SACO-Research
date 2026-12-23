# SAMOGA and SACO: self-adaptive GA scheduling for cloud tasks

Software artefact for the BSc dissertation (module NB6012CEM) by Sohan Weerasinghe.

The project asks whether success-history parameter adaptation (SHADE style) of a
genetic algorithm's crossover rate (CR) and mutation rate (MR) schedules cloud
tasks onto virtual machines better than a fixed-rate GA or a fitness-adaptive GA,
when every VM has limits on CPU cores, RAM, storage and bandwidth.

It has two parts:

* **SAMOGA** (`samoga_fixed_repaired/`): the research engine. A Java 17 / Maven
  library and command-line runner (`com.samoga.SamogaRunner`) with the three GA
  modes (`shade`, `fixed`, `adaptive`), the Alibaba 2018 trace parser, the
  heterogeneous four-resource VM fleet, capacity repair, and the experiment
  scripts used for the dissertation results.
* **SACO** (`saco_full_build_repaired/`): a control plane that uses SAMOGA as a
  library. A Spring Boot backend (REST API, capacity validator, execution
  simulation) and a React/Vite console for submitting workloads and inspecting
  schedules. With `capacityAware` on, SACO only lets a task use a VM that fits
  it on all four resources (CPU cores, RAM, storage, bandwidth), and the
  execution simulation checks that tasks running at the same time on a VM never
  reserve more than its capacity on any of the four. The console's Fair comparison
  page tunes the three GA modes equally, tests them on the same seeds and runs
  significance tests. A user's own algorithm, written as a short script, can be
  added to that comparison. The Trace import page turns the public Alibaba 2018,
  Google 2011 and Azure 2020 traces into workloads. The Sensitivity view shows how
  much each result moves when the settings change. Every experiment can be saved
  as a file that others can run again to check the numbers. Teaching mode
  explains one generation step by step, and weight sliders show how the ranking
  depends on the weights of makespan, cost and balance. Cost uses example prices
  and is not part of the dissertation. The dissertation results come from
  running SAMOGA directly, not through SACO.

## Repository layout

| Folder | Contents |
|---|---|
| `samoga_fixed_repaired/` | SAMOGA source, unit tests, `scripts/` (study runners, plots). Details in its own [README](samoga_fixed_repaired/README.md). |
| `saco_full_build_repaired/backend/` | SACO Spring Boot backend. `libs/samoga-framework-1.0.0.jar` is the SAMOGA build it uses. |
| `saco_full_build_repaired/frontend/` | SACO React console (Vite). |
| `saco-e2e/` | Playwright end-to-end tests for the SACO console. |
| `checks/` | Cross-component verification scripts (`run_checks.py`). |
| `fixtures/` | Example requests and verified results for SACO. |
| `research-tools/`, `research-workloads/` | Synthetic workload generator, the generated cross-workload task/VM sets, and significance analysis. |
| `experiments/` | Summary CSVs of the October synthetic experiments, run with an earlier SHADE version (see [experiments/README.md](experiments/README.md)). |
| `results/` | Alibaba experiments: default settings and the equal-tuning comparison (see [results/README.md](results/README.md)). |
| `start.sh` | Starts the SACO backend and console together. |

## Requirements

* Java 17 or newer (tested with OpenJDK 21) and Maven 3.9+
* Node.js 18+ and npm (tested with Node 24), only for the SACO console
* Python 3.10+ with `numpy`, `scipy`, `pandas` and `matplotlib`, only for the
  study scripts and plots
* The Alibaba 2018 `batch_task.csv` file, only for the Alibaba experiments
  (see below). Synthetic runs and all tests except one work without it.

## Build and test

```bash
# SAMOGA (skip the one test that needs the full Alibaba trace)
cd samoga_fixed_repaired
mvn clean package -Dtest='!AlibabaTraceSmokeTest' -Dsurefire.failIfNoSpecifiedTests=false

# SACO backend
cd ../saco_full_build_repaired/backend
mvn clean package

# SACO console
cd ../frontend
npm ci
npm run build
```

## Run

**A SAMOGA run on a synthetic workload** (no dataset needed):

```bash
cd samoga_fixed_repaired
java -cp target/samoga-framework-1.0.0.jar com.samoga.SamogaRunner \
  --mode synthetic --tasks 50 --vms 5 --gen 50 --algorithm shade --seed 1 \
  --output output/synthetic/
```

It prints the schedule metrics and writes convergence, schedule, RSI and summary
files to `output/synthetic/`.

**A SAMOGA run on the Alibaba trace** (heterogeneous VMs, capacity enforced):

```bash
java -cp target/samoga-framework-1.0.0.jar com.samoga.SamogaRunner \
  --mode alibaba --file /path/to/batch_task.csv \
  --tasks 1000 --vms 10 --pop 20 --gen 650 --budget 10000 \
  --disable-convergence true --algorithm shade --seed 1 --sample-seed 2026 \
  --task-cache output/alibaba-1000-cache.csv --output output/alibaba/
```

The first run scans the whole trace (a few minutes). `--task-cache` stores the
1,000 sampled rows so later runs start immediately.

**The SACO console:**

```bash
bash start.sh
```

Then open http://localhost:3001. The backend serves its API and extra pages on
http://localhost:8080 (`/capacity.html`, `/assignment-import.html`,
`/capacity-optimize.html`). The guide in
[saco_full_build_repaired/SACO_CONSOLE_GUIDE.md](saco_full_build_repaired/SACO_CONSOLE_GUIDE.md)
walks through a first check.

## Main finding

With equal tuning, SHADE and the fixed GA are statistically tied (mean fitness
0.5217 and 0.5239, p = 0.06), and both beat Round-Robin and Min-Min. With default
settings SHADE is about 4% better than the fixed GA. SHADE's advantage is that it
depends less on its settings, not that it beats a well-tuned fixed GA. Details in
[results/README.md](results/README.md).

## Reproducing the main experiments

The default-settings results come from
`samoga_fixed_repaired/scripts/run_comparison.py`. It runs all three
GA modes on the same seeds, checks that every run used exactly the evaluation
budget with zero capacity violations, and writes `results.csv`, `aggregate.csv`
and `paired_tests.csv` (paired t-test and Wilcoxon signed-rank, Holm-corrected).
It refuses to overwrite an existing folder.

```bash
cd samoga_fixed_repaired
mvn clean package -DskipTests
python3 scripts/run_comparison.py --dataset /path/to/batch_task.csv \
  --tasks 1000 --seeds 30 --budget 10000 --generations 650 \
  --vm-profile heterogeneous --output ../results/my-rerun
```

To repeat the equal-tuning comparison (tuned SHADE, fixed GA and
fitness-adaptive GA, with Round-Robin and Min-Min):

```bash
python3 scripts/run_tuned_comparison.py --dataset /path/to/batch_task.csv \
  --output ../results/my-tuned-rerun
```

Run `python3 scripts/run_comparison.py --help` for all options
(including the fairness-aging ablation and `--resource-model`). The full study
is 90 runs of 10,000 evaluations each and takes a few minutes on a laptop, plus one scan
of the full trace on the first run.

The synthetic cross-workload experiments use
`research-tools/generate_cross_workloads.py` and
`research-tools/analyze_cross_workloads.py` with the task sets in
`research-workloads/`.

## Dataset: Alibaba cluster trace 2018

The raw trace is not included because of its size and because it is distributed
by Alibaba, not by this project. To get it:

1. Go to the official page,
   [alibaba/clusterdata cluster-trace-v2018](https://github.com/alibaba/clusterdata/blob/master/cluster-trace-v2018/trace_2018.md),
   and follow its download instructions (Alibaba asks for a short survey first).
2. Download `batch_task.tar.gz` (about 125 MB). Its SHA-256 should be
   `7c4b32361bd1ec2083647a8f52a6854a03bc125ca5c202652316c499fbf978c6`.
3. Extract it: `tar -xzf batch_task.tar.gz` gives `batch_task.csv`.
4. Pass its path with `--file` (runner) or `--dataset` (study script), or put it at
   `datasets/alibaba-2018/batch_task.csv` in this repository, which the study
   script uses by default and git ignores.

Only single-instance, terminated batch tasks are used, sampled reproducibly with
`--sample-seed` (2026 in all reported runs).

## Modelling assumptions

These are design choices, not measurements, and are stated in the dissertation:

* **Storage and bandwidth demands are generated.** The trace has CPU, memory and
  duration but no storage or bandwidth. Each task gets storage from
  LogNormal(median 2,048 MB, sigma 1.0) clamped to [100 MB, 100 GiB] and bandwidth
  from LogNormal(median 100 Mbps, sigma 1.0) clamped to [1, 1,000 Mbps], seeded by
  the task's trace row and `--resource-seed` (default 2026), independent of the
  GA seed. `--resource-model proxy` gives the earlier derived values instead.
* **VM fleet.** 10 VMs of three types: 4 standard (1 core, 2 GiB RAM, 25 GiB
  storage, 500 Mbps, 1000 MIPS), 4 high-cpu (2 cores, 4 GiB, 50 GiB, 1 Gbps,
  2000 MIPS) and 2 compute-optimized (4 cores, 8 GiB, 100 GiB, 2 Gbps, 4000 MIPS).
  `--vm-profile legacy` restores the earlier uniform fleet.
* **Capacity.** A task may only run on a VM that has at least its demand in all
  four resources. Tasks on a VM run one after another.
* **Objective** (lower is better): 0.40 normalised makespan + 0.20 RAM load CV +
  0.15 storage load CV + 0.15 bandwidth load CV + 0.10 (1 - Jain fairness).
* Independent tasks only: DAG dependencies and arrival times in the trace are not
  part of the GA objective.
* SACO's `libs/samoga-framework-1.0.0.jar` is built from the current
  `samoga_fixed_repaired/` source. After changing SAMOGA, rebuild it and copy its
  jar into `saco_full_build_repaired/backend/libs/` before building the backend.
* By default SACO balances the raw RAM, storage and bandwidth load of each VM. The
  Alibaba experiments divide that load by the VM's capacity. Fitness values from
  the console are comparable with `results/` only with "Balance load by VM size"
  (`balanceByVmSize` in the API) switched on.

## Dataset terms

The Alibaba trace keeps its own terms from its publisher.
