# SAMOGA Framework v1.0.0

**Self-adaptive genetic algorithm for four-resource cloud task-to-VM scheduling**

SAMOGA is the research core of this project. It assigns independent tasks to
VMs with a genetic algorithm and compares three ways of setting the crossover
rate (CR) and mutation rate (MR):

| Mode (`--algorithm`) | How CR/MR are set |
|---|---|
| `shade` | Success-history adaptation (SHADE/SHAGA style). Each offspring samples its own CR from N(μ, 0.1) and MR from Cauchy(μ, 0.1), with μ taken from a random slot of an H=10 memory. When an offspring beats its parent, the CR/MR it used are recorded with the improvement; at the end of the generation one memory slot is set to the improvement-weighted Lehmer mean of those values. |
| `fixed` | CR = 0.50, MR = 0.05 (configurable with `--cr`, `--mr`). |
| `adaptive` | Fitness-adaptive rule (Srinivas & Patnaik style), CR in [0.50, 0.90], MR in [0.01, 0.10]. |

All modes share the same GA: decimal task→VM encoding, 10% elitism, tournament
selection (k=3), uniform crossover, per-gene mutation, greedy parent
replacement, and a fairness-aging step. Runs are reproducible from `--seed`, and
`--budget` caps the number of objective evaluations identically for all modes.

## Workload and resource model

* **Alibaba 2018 batch tasks** (`--mode alibaba --file batch_task.csv`):
  single-instance, terminated tasks, sampled reproducibly with `--sample-seed`.
  CPU cores, memory and duration come from the trace. Length (MI) is
  cores × 1000 MIPS × duration. RAM is plan_mem × 128 GB.
  **Storage and bandwidth are not in the trace.** By default
  (`--resource-model lognormal`) they are drawn independently of RAM, CPU and
  each other: storage ~ LogNormal(median 2,048 MB, σ = 1.0) clamped to
  [100 MB, 100 GiB], bandwidth ~ LogNormal(median 100 Mbps, σ = 1.0) clamped to
  [1, 1,000 Mbps] (`parser/ResourceDemandModel.java`). Each task's values depend
  only on its trace row and `--resource-seed` (default 2026), never on the GA
  seed. These distributions are modelling assumptions, not measurements.
  `--resource-model proxy` restores the earlier derived values
  (`storage = 500 MB + 0.5 × RAM`, `bandwidth = 10 Mbps + 100 × cores`).
* **Synthetic** (`--mode synthetic`) and legacy Google `task_events`
  (`--mode trace`) inputs are also supported.

### Capacity constraints and heterogeneous VMs

With `--vm-profile heterogeneous` (the default in Alibaba mode) the fleet uses
three VM types, assigned with the same seeded draw as the VM speeds in earlier
experiments:

| Type | MIPS | Cores | RAM | Storage | Bandwidth |
|---|---|---|---|---|---|
| standard | 1000 | 1 | 2 GiB | 25 GiB | 500 Mbps |
| high-cpu | 2000 | 2 | 4 GiB | 50 GiB | 1 Gbps |
| compute-optimized | 4000 | 4 | 8 GiB | 100 GiB | 2 Gbps |

A task may only be placed on a VM that has at least its demand in **all four
resources** (CPU cores, RAM, storage, bandwidth), the same per-task rule SACO
uses. The engine enforces this by repair: a gene pointing at an ineligible VM is
moved to a random eligible VM before evaluation, so every evaluated schedule is
feasible. A task that fits no VM stops the run with an `INFEASIBLE` error.
Because tasks on a VM run one after another in this model, per-task fit is the
whole capacity condition; the total RAM/storage/bandwidth assigned to a VM is a
balance objective, measured relative to the VM's capacity.

`--vm-profile legacy` restores the earlier fleet (32 GB RAM, 1 TB storage and
10 Gbps on every VM, no capacity check) and reproduces earlier results exactly.
`--capacity true|false` turns the check on or off independently.

### Objective (lower is better)

```
F = 0.40 × normalised makespan
  + 0.20 × RAM load CV + 0.15 × storage load CV + 0.15 × bandwidth load CV
  + 0.10 × (1 − Jain fairness of task counts)
```

Makespan is normalised by a lower bound (total MI / total MIPS); the CV terms
can exceed 1. `--makespan-weight` changes the first weight and rescales the
rest. RSI (`1 − σ/μ` of fitness under ±10% duration noise, 30 trials) is
reported for the final schedule.

## Running

```bash
mvn clean package -DskipTests

# One Alibaba run (heterogeneous VMs, capacity enforced)
java -cp target/samoga-framework-1.0.0.jar com.samoga.SamogaRunner \
  --mode alibaba --file ../../datasets/alibaba-2018/batch_task.csv \
  --tasks 1000 --vms 10 --pop 20 --gen 650 --budget 10000 \
  --disable-convergence true --algorithm shade --seed 1 --sample-seed 2026 \
  --task-cache output/alibaba-1000-cache.csv --output output/

# 30-seed comparison of all three modes with paired tests
python3 scripts/run_inspection_fix_study.py --tasks 1000 --seeds 30 \
  --budget 10000 --generations 650 --vm-profile heterogeneous \
  --output ../experiments/<new-folder>
```

The study script refuses to overwrite an existing folder, checks that every run
used exactly the budget and has zero capacity violations, and writes
`results.csv`, `aggregate.csv` and `paired_tests.csv` (paired t-test and
Wilcoxon signed-rank, Holm-corrected per metric).

Tests: `mvn test` (`AlibabaTraceSmokeTest` reads the full trace and is slow;
skip it with `-Dtest='!AlibabaTraceSmokeTest'`).

## Known limitations

* Storage and bandwidth demands are assumed distributions (see above). With the
  older `proxy` model they are derived from RAM and CPU, and the storage and
  bandwidth constraints never exclude a VM that the RAM and CPU constraints allow.
* Independent tasks only: Alibaba DAG dependencies and arrival times are not
  modelled by the GA objective.
* The fairness-aging step evaluates a candidate (one unit of budget each time
  it fires) and keeps it only if it is no worse than the current best.
* The comparison set is fixed-rate GA and fitness-adaptive GA. Min-Min
  (`benchmark/AlibabaBaselineRunner`) exists but is not part of the main study.

SHADE basis: R. Tanabe and A. Fukunaga, "Success-history based parameter
adaptation for Differential Evolution," IEEE CEC 2013. SHAGA: V. Stanovov,
S. Akhmedova and E. Semenkin, success-history adaptive GA, 2019.
