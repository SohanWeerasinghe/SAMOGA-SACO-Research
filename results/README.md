# Results summary

## Equal-tuning comparison (20 December 2026)

Each GA mode got the same tuning effort (6 settings each) on a separate task
sample and separate seeds. The chosen settings were then run on the test sample
below with seeds 1 to 30. Lower fitness is better.

| | Tuned SHADE | Tuned fixed GA | Tuned fitness-adaptive GA |
|---|---|---|---|
| Mean fitness | 0.5217 | 0.5239 | 0.5274 |
| Mean makespan (normalised) | 1.261 | 1.258 | 1.277 |

* SHADE and the fixed GA are statistically tied (SHADE better on 19 of 30 seeds,
  Holm-corrected p = 0.06).
* SHADE beats the fitness-adaptive GA (23 of 30 seeds, p = 0.004).
* SHADE depends least on its settings: mean fitness varied by 0.009 across its
  settings, against 0.031 for the fixed GA and 0.052 for the fitness-adaptive GA.

So the 4% gap below comes from comparing default settings. It does not show that
SHADE beats a well-tuned fixed GA. Details:
[equal-tuning/README.md](equal-tuning/README.md).

## Both formulas at three sizes (24 December 2026)

The equal-tuning comparison was repeated at 100, 500 and 1,000 tasks, with the main
formula and with the formula of the project proposal. SHADE and the tuned fixed GA have
no clear difference in 5 of the 6 cases, and SHADE depends least on its settings in all 6.
Details, computation time and how SHADE's rates change:
[two-formulas/README.md](two-formulas/README.md).

## Default-settings experiments (13 December 2026)

 Full write-up:
[default-settings/REPORT.md](default-settings/REPORT.md).

**Setup:** 1,000 Alibaba batch tasks (sample seed 2026), 10 heterogeneous VMs
with four-resource capacity enforced, population 20, exactly 10,000 objective
evaluations per run, GA seeds 1 to 30, paired by seed. Lower fitness is better.

**Default settings** (generated log-normal storage and bandwidth, folder
`main/`):

| Metric (mean of 30 seeds) | SHADE | Fixed GA | Fitness-adaptive GA |
|---|---|---|---|
| Fitness | **0.5306** | 0.5542 | 0.5561 |
| Makespan (normalised) | 1.272 | **1.262** | 1.273 |
| RAM load CV | **0.009** | 0.040 | 0.030 |
| Storage load CV | **0.062** | 0.141 | 0.141 |
| Bandwidth load CV | **0.020** | 0.091 | 0.086 |
| Fairness penalty | 0.075 | **0.065** | 0.070 |

* With default settings, SHADE beats the fixed GA on all 30 seeds (about 4% lower fitness, Holm-corrected
  p < 1e-8) and the fitness-adaptive GA on 29 of 30 (p < 1e-7).
* The gain comes from much better RAM, storage and bandwidth balance. SHADE's
  makespan and task-count fairness are slightly worse than the fixed GA's.
* With the earlier uniform VM fleet and no capacity limits, the fixed GA wins
  (0.4404 vs SHADE 0.4598), so the SHADE advantage depends on the
  capacity-constrained setting.

Each folder holds `experiment_config.json`, `results.csv` (one row per run),
`aggregate.csv` (mean, std, median) and `paired_tests.csv` (paired t-test and
Wilcoxon, Holm-corrected). Re-run with
`samoga_fixed_repaired/scripts/run_comparison.py` (see the main README).
