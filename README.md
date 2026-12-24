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
  reserve more than its capacity on any of the four. The console's fair
  comparison tunes the three GA modes equally, tests them on the same seeds and runs
  significance tests. A user's own algorithm, written as a short script, can be
  added to that comparison. The Trace import page turns the public Alibaba 2018,
  Google 2011 and Azure 2020 traces into workloads. The Sensitivity view shows how
  much each result moves when the settings change. Every experiment can be saved
  as a file that others can run again to check the numbers. Teaching mode
  explains one generation step by step, and weight sliders show how the ranking
  depends on the weights of makespan, cost and balance. Cost uses example prices
  and is not part of the dissertation. The dissertation results come from
  running SAMOGA directly. SACO uses the same engine and starts with the same
  settings, so a run in SACO with the same tasks, VMs, settings and seed gives
  the same fitness.

## Quick start

With Java 17 or newer, Maven and Node.js installed (see [Requirements](#requirements)):

```bash
git clone https://github.com/SohanWeerasinghe/SAMOGA-SACO-Research.git
cd SAMOGA-SACO-Research
bash start.sh
```

The first start builds the backend and downloads the packages it needs, which takes a
few minutes. When the terminal shows the address http://localhost:3001, open it in
Chrome and click **Run it now**. An example workload is already loaded and no dataset is
needed. Ctrl+C in the terminal stops everything.

![The start page of the console](docs/images/start-page.png)

| | |
|---|---|
| ![Result of one run](docs/images/result.png) | ![Fair comparison](docs/images/fair-comparison.png) |
| One run: what each VM does over time | Fair comparison: is the difference real or chance? |
| ![Teaching mode](docs/images/teaching-mode.png) | ![Weight sliders in dark mode](docs/images/weight-sliders.png) |
| Teaching mode: one generation, step by step | Weight sliders, shown in dark mode |

The pictures show the example workload of 50 tasks and 10 VMs, not the dissertation
results.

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
| `results/` | Alibaba experiments: default settings, the equal-tuning comparison and both formulas at three sizes (see [results/README.md](results/README.md)). |
| `start.sh` | Starts the SACO backend and console together, and builds the backend the first time. |
| `render.yaml` | Settings for hosting SACO on Render, see [Host it online](#host-it-online). |
| `docs/images/` | Pictures of the console for this page. |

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
bash start.sh   # from the repository root
```

Then open http://localhost:3001. The guide in
[saco_full_build_repaired/SACO_CONSOLE_GUIDE.md](saco_full_build_repaired/SACO_CONSOLE_GUIDE.md)
explains every page. The backend serves its API and three extra pages on
http://localhost:8080 (`/capacity.html`, `/assignment-import.html`,
`/capacity-optimize.html`). `start.sh` only builds the backend when it is missing, so
after a change to the backend, build it again with the commands above.

## Host it online

SACO can run on a public address with the free plan of [Render](https://render.com).
Render reads `render.yaml`, builds `saco_full_build_repaired/Dockerfile` and serves the
console and the backend together from one address.

1. Sign up at [dashboard.render.com](https://dashboard.render.com) with the GitHub account
   that holds this repository (or a fork of it).
2. Click **New**, then **Blueprint**, and connect the repository.
3. Give the Blueprint a name, keep the branch `main`, and check that the plan shown is free.
4. Click **Deploy Blueprint** and wait until the service `saco` is live. Its page shows the
   address, which ends in `onrender.com`.

After that, every push to `main` updates the site. To take it offline, suspend or delete
the service in its settings on Render.

What to expect from the free plan:

* **It sleeps.** After 15 minutes without visitors Render stops the server. The next visitor
  waits about a minute while it starts again. Results stay in the visitor's browser, but an
  experiment that was still running is lost.
* **It is slow.** The free server has a tenth of a processor and 512 MB of memory. In a test
  with the same limits, the fair comparison of the example workload took about two minutes.
* **Experiments are limited**, because anyone with the address can start them: up to 1,000
  tasks, 200 VMs and 200 million task evaluations (tasks x evaluations x runs) per
  experiment, and only a few at once. The page says so when one is refused. Change
  the limit with the environment variable `SACO_ONLINE_MAX_WORK` on Render.
* Only the console and the addresses it needs can be reached. There is no login.

`start.sh` has none of these limits.

## Main finding

With equal tuning, SHADE and the fixed GA are statistically tied (mean fitness
0.5217 and 0.5239, p = 0.06), and both beat Round-Robin and Min-Min. With default
settings SHADE is about 4% better than the fixed GA. SHADE's advantage is that it
depends less on its settings, not that it beats a well-tuned fixed GA.

The same comparison at 100, 500 and 1,000 tasks, with the main formula and with the
formula of the project proposal, gives no clear difference between SHADE and the tuned
fixed GA in 5 of 6 cases. SHADE needs 5% to 7% more computation time. Details in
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
  This is the main formula. The formula in the project proposal is also available,
  to check whether the conclusions depend on it: 0.50 normalised makespan + 0.125
  each for the CPU, RAM, storage and bandwidth load CV. Use `--formula proposal` in
  the runner and the study scripts, or Proposal formula in the console. CPU load is
  the requested cores. CPU balance is measured with both formulas.
* Independent tasks only: DAG dependencies and arrival times in the trace are not
  part of the GA objective.
* SACO's `libs/samoga-framework-1.0.0.jar` is built from the current
  `samoga_fixed_repaired/` source. After changing SAMOGA, rebuild it and copy its
  jar into `saco_full_build_repaired/backend/libs/` before building the backend.
* The console starts with the settings of the Alibaba experiments: population 20,
  10,000 evaluations without an early stop, capacity limits on, and load divided by
  the VM's capacity ("Balance load by VM size"). The API keeps its older defaults, so
  that saved experiment files still give the same numbers. Set `populationSize`,
  `maxGenerations`, `maxEvaluations`, `earlyStop`, `capacityAware` and
  `balanceByVmSize` yourself when you call it directly.

## Limits

* **One real workload for the main result.** The dissertation comparison uses one sample
  of Alibaba tasks (100, 500 and 1,000 of them), 10 VMs and two sets of objective weights.
  Other workloads can give another order.
* **A simple search comes close.** On the same Alibaba tasks, the hill-climbing example
  of the Your algorithm page reached a mean fitness of 0.5258, against 0.5217 for SHADE,
  with no clear difference between them. The results do not show that a genetic
  algorithm is needed for this workload.
* **Tuning in the console is less strict.** The fair comparison tunes on the workload it
  tests, only with other seeds. The dissertation tuned on a separate task sample.
* **Prices are examples.** The cost in the weight sliders uses made-up prices per hour,
  not those of a provider.
* **The example workload is not the dissertation workload.** On its 50 tasks the tuned
  fixed GA beats SHADE clearly (0.5347 against 0.5509). SHADE is not better on every
  workload.
* **Teaching mode is small.** It shows at most 24 tasks, 8 VMs and 30 generations with a
  population of 10. It explains the method and is not evidence for it.
* **Everything is simulated.** SACO checks and simulates schedules. It does not run tasks
  on real machines.
* **Tested in Chrome only.** Safari, Firefox and Edge were not tested.

## Dataset terms

The Alibaba trace keeps its own terms from its publisher.
