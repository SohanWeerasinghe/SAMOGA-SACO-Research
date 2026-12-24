# Both formulas at 100, 500 and 1,000 tasks (24 December 2026)

This study repeats the equal-tuning comparison at three problem sizes and with two
ways to score a schedule. It was decided before the runs that the main formula stays
the main one and that both are reported, whatever they show.

* **Main formula:** 40% makespan, 20% RAM, 15% storage and 15% bandwidth balance, 10%
  task fairness. The software has used it from the start.
* **Proposal formula:** 50% makespan and 12.5% each for CPU, RAM, storage and bandwidth
  balance, as written in the project proposal.

Balance is the coefficient of variation (CV) of the load divided by the size of the VM.
CPU load is the requested cores. Lower is better everywhere. Fitness values of the two
formulas cannot be compared with each other.

## What it shows

* **SHADE and the tuned fixed GA are mostly tied.** In 5 of the 6 cases there is no clear
  difference. SHADE is clearly better only at 100 tasks with the proposal formula. Even
  there it is not better than the fixed GA with its default rate (0.6703 against 0.6720):
  the rate that was best on the tuning tasks was a poor choice for the test tasks.
* **SHADE is clearly better than the fitness-adaptive GA in 2 of the 6 cases** and never
  clearly worse than either GA.
* **SHADE depends least on its settings in all 6 cases.**
* **The conclusion does not depend on the formula at 500 and 1,000 tasks for SHADE against
  the fixed GA.** Against the fitness-adaptive GA it does: the difference is clear at 1,000
  tasks only with the main formula, and at 500 tasks only with the proposal formula.
* All three GAs have a lower mean fitness than Round-Robin and Min-Min in every case.
* **SHADE costs 5% to 7% more computation time** than the fixed GA.

## Mean fitness of the tuned GAs (30 seeds)

| Formula | Tasks | SHADE | Fixed GA | Fitness-adaptive GA | Round-Robin | Min-Min |
|---|---|---|---|---|---|---|
| Main | 100 | 0.5571 | 0.5711 | 0.5752 | 2.023 | 1.181 |
| Main | 500 | 0.5048 | 0.5071 | 0.5027 | 1.113 | 0.829 |
| Main | 1,000 | 0.5217 | 0.5239 | 0.5273 | 1.171 | 0.780 |
| Proposal | 100 | 0.6703 | 0.7176 | 0.6859 | 2.470 | 1.336 |
| Proposal | 500 | 0.6126 | 0.6159 | 0.6217 | 1.344 | 0.971 |
| Proposal | 1,000 | 0.6397 | 0.6384 | 0.6408 | 1.418 | 0.919 |

## Differences

"Difference" is the first GA minus the second, so a negative number favours the first. The
p-values are Holm-corrected. "Clear" needs both tests below 0.05. The
intervals are not corrected for testing three pairs, so an interval that just misses zero is not enough.

| Formula | Tasks | Pair | Difference (95% CI) | dz | Seeds won | p (t-test / Wilcoxon) | Clear? |
|---|---|---|---|---|---|---|---|
| Main | 100 | SHADE vs Fixed GA | -0.0140 (-0.0275 to -0.0004) | -0.39 | 23 vs 7 | 0.130 / 0.066 | no |
| Main | 100 | SHADE vs Fitness-adaptive GA | -0.0181 (-0.0398 to +0.0036) | -0.31 | 16 vs 14 | 0.197 / 0.524 | no |
| Main | 100 | Fixed GA vs Fitness-adaptive GA | -0.0041 (-0.0250 to +0.0167) | -0.07 | 12 vs 18 | 0.688 / 0.761 | no |
| Main | 500 | SHADE vs Fixed GA | -0.0023 (-0.0065 to +0.0018) | -0.21 | 19 vs 11 | 0.510 / 0.473 | no |
| Main | 500 | SHADE vs Fitness-adaptive GA | +0.0020 (-0.0023 to +0.0064) | 0.18 | 13 vs 17 | 0.510 / 0.473 | no |
| Main | 500 | Fixed GA vs Fitness-adaptive GA | +0.0044 (-0.0010 to +0.0097) | 0.31 | 11 vs 19 | 0.313 / 0.438 | no |
| Main | 1,000 | SHADE vs Fixed GA | -0.0022 (-0.0044 to +0.0001) | -0.36 | 19 vs 11 | 0.055 / 0.070 | no |
| Main | 1,000 | SHADE vs Fitness-adaptive GA | -0.0056 (-0.0089 to -0.0023) | -0.64 | 23 vs 7 | 0.004 / 0.002 | SHADE better |
| Main | 1,000 | Fixed GA vs Fitness-adaptive GA | -0.0034 (-0.0063 to -0.0006) | -0.45 | 20 vs 10 | 0.039 / 0.062 | no |
| Proposal | 100 | SHADE vs Fixed GA | -0.0472 (-0.0719 to -0.0225) | -0.71 | 24 vs 6 | 0.002 / 0.002 | SHADE better |
| Proposal | 100 | SHADE vs Fitness-adaptive GA | -0.0155 (-0.0364 to +0.0054) | -0.28 | 18 vs 12 | 0.140 / 0.124 | no |
| Proposal | 100 | Fixed GA vs Fitness-adaptive GA | +0.0317 (+0.0058 to +0.0577) | 0.46 | 8 vs 22 | 0.037 / 0.020 | Fitness-adaptive GA better |
| Proposal | 500 | SHADE vs Fixed GA | -0.0034 (-0.0085 to +0.0018) | -0.24 | 15 vs 15 | 0.233 / 0.465 | no |
| Proposal | 500 | SHADE vs Fitness-adaptive GA | -0.0091 (-0.0157 to -0.0025) | -0.52 | 20 vs 10 | 0.025 / 0.046 | SHADE better |
| Proposal | 500 | Fixed GA vs Fitness-adaptive GA | -0.0057 (-0.0130 to +0.0015) | -0.30 | 19 vs 11 | 0.233 / 0.269 | no |
| Proposal | 1,000 | SHADE vs Fixed GA | +0.0013 (-0.0017 to +0.0042) | 0.16 | 11 vs 19 | 0.779 / 0.598 | no |
| Proposal | 1,000 | SHADE vs Fitness-adaptive GA | -0.0012 (-0.0045 to +0.0021) | -0.13 | 17 vs 13 | 0.779 / 0.598 | no |
| Proposal | 1,000 | Fixed GA vs Fitness-adaptive GA | -0.0024 (-0.0048 to -0.0001) | -0.39 | 21 vs 9 | 0.124 / 0.182 | no |

## How much the settings matter

Distance between the best and the worst of the 6 settings, in mean fitness on the tuning
sample.

| Formula | Tasks | SHADE | Fixed GA | Fitness-adaptive GA |
|---|---|---|---|---|
| Main | 100 | 0.016 | 0.035 | 0.037 |
| Main | 500 | 0.008 | 0.019 | 0.038 |
| Main | 1,000 | 0.009 | 0.036 | 0.054 |
| Proposal | 100 | 0.030 | 0.056 | 0.045 |
| Proposal | 500 | 0.008 | 0.028 | 0.043 |
| Proposal | 1,000 | 0.011 | 0.038 | 0.044 |

## Makespan and balance of the tuned GAs

Makespan is divided by its lower bound.

| Formula | Tasks | GA | Makespan | CPU CV | RAM CV | Storage CV | Bandwidth CV | Fairness penalty |
|---|---|---|---|---|---|---|---|---|
| Main | 100 | SHADE | 1.263 | 0.1169 | 0.0554 | 0.1275 | 0.0765 | 0.1013 |
| Main | 100 | Fixed GA | 1.312 | 0.1066 | 0.0533 | 0.1061 | 0.0616 | 0.1040 |
| Main | 100 | Fitness-adaptive GA | 1.309 | 0.1250 | 0.0643 | 0.1126 | 0.0762 | 0.1024 |
| Main | 500 | SHADE | 1.209 | 0.0648 | 0.0128 | 0.0508 | 0.0165 | 0.0857 |
| Main | 500 | Fixed GA | 1.225 | 0.0539 | 0.0092 | 0.0335 | 0.0118 | 0.0863 |
| Main | 500 | Fitness-adaptive GA | 1.210 | 0.0591 | 0.0106 | 0.0397 | 0.0155 | 0.0830 |
| Main | 1,000 | SHADE | 1.261 | 0.0507 | 0.0070 | 0.0437 | 0.0115 | 0.0765 |
| Main | 1,000 | Fixed GA | 1.258 | 0.0526 | 0.0163 | 0.0500 | 0.0168 | 0.0731 |
| Main | 1,000 | Fitness-adaptive GA | 1.276 | 0.0490 | 0.0076 | 0.0410 | 0.0093 | 0.0769 |
| Proposal | 100 | SHADE | 1.258 | 0.0557 | 0.0733 | 0.1100 | 0.0930 | 0.1328 |
| Proposal | 100 | Fixed GA | 1.349 | 0.0541 | 0.0663 | 0.1266 | 0.0970 | 0.1246 |
| Proposal | 100 | Fitness-adaptive GA | 1.285 | 0.0557 | 0.0663 | 0.1260 | 0.0979 | 0.1367 |
| Proposal | 500 | SHADE | 1.201 | 0.0135 | 0.0227 | 0.0462 | 0.0134 | 0.1002 |
| Proposal | 500 | Fixed GA | 1.212 | 0.0126 | 0.0231 | 0.0301 | 0.0120 | 0.1038 |
| Proposal | 500 | Fitness-adaptive GA | 1.220 | 0.0169 | 0.0243 | 0.0384 | 0.0151 | 0.1003 |
| Proposal | 1,000 | SHADE | 1.256 | 0.0070 | 0.0268 | 0.0461 | 0.0135 | 0.0923 |
| Proposal | 1,000 | Fixed GA | 1.255 | 0.0098 | 0.0225 | 0.0447 | 0.0099 | 0.0909 |
| Proposal | 1,000 | Fitness-adaptive GA | 1.256 | 0.0085 | 0.0255 | 0.0554 | 0.0140 | 0.0908 |

No run broke a capacity limit.

## How SHADE's rates change during a run

Average of the rates drawn by tuned SHADE, over 30 seeds.

| Formula | Tasks | Crossover: first 10%, middle, last 10% | Mutation: first 10%, middle, last 10% | Children that improve: first 10%, last 10% |
|---|---|---|---|---|
| Main | 100 | 0.53, 0.69, 0.72 | 0.057, 0.022, 0.021 | 12%, 0.3% |
| Main | 500 | 0.54, 0.79, 0.77 | 0.064, 0.033, 0.033 | 14%, 1.2% |
| Main | 1,000 | 0.53, 0.79, 0.78 | 0.051, 0.016, 0.015 | 15%, 2.9% |
| Proposal | 100 | 0.53, 0.67, 0.68 | 0.058, 0.022, 0.021 | 13%, 0.3% |
| Proposal | 500 | 0.53, 0.79, 0.78 | 0.051, 0.016, 0.015 | 14%, 1.4% |
| Proposal | 1,000 | 0.58, 0.79, 0.75 | 0.050, 0.015, 0.015 | 17%, 3.0% |

SHADE starts from a crossover rate of 0.50 and a mutation rate of 0.05. In every case it
moves to more crossover (0.68 to 0.78) and less mutation (0.015 to 0.033). Most of the change
happens in the first half of the run. `shade_rates.csv` also has the default settings, where the wider
spread keeps the mutation rate near 0.07. This fits the results: tuning helps SHADE mainly by
letting it reach a low mutation rate, which a tuned fixed GA has from the start.

## Computation time

Measured separately with the main formula, one run at a time, on a computer with 4 processors.
Seconds for the search only, without starting Java or reading the tasks.

| Tasks | SHADE (s) | Fixed GA (s) | Fitness-adaptive GA (s) | SHADE vs fixed GA (95% CI) |
|---|---|---|---|---|
| 100 | 0.155 | 0.144 | 0.152 | +0.010 s, +7% (+0.005 to +0.016) |
| 500 | 0.412 | 0.387 | 0.390 | +0.025 s, +7% (+0.015 to +0.035) |
| 1,000 | 0.654 | 0.623 | 0.648 | +0.031 s, +5% (+0.018 to +0.044) |

## Method and limits

* As in [equal-tuning](../equal-tuning/README.md): 6 settings per GA, tuned on sample 2027 with
  seeds 101 to 110, tested on sample 2026 with seeds 1 to 30, 10 VMs of three sizes, population
  20 and 10,000 evaluations per run. Tuning was repeated for every size and formula.
* **The test sample is not fresh.** Sample 2026 was already used while the project was being
  developed. The 100 and 500 tasks are also part of the 1,000, so the three sizes are not
  independent.
* With 1,000 tasks and the main formula, the SHADE and fixed GA runs are identical to
  `equal-tuning/`. A few fitness-adaptive runs differ because of the computer, as described there.
* One trace, one fleet and one evaluation budget.

## Files

Each folder is named after the formula and the number of tasks.

* `experiment_config.json`: all settings, seeds and the chosen settings
* `results.csv`: every test run
* `paired_tests.csv`: paired t-test, Wilcoxon, 95% confidence interval and Cohen's dz for every metric
* `tuning_summary.csv`, `baselines.csv`: as in `equal-tuning/`

## Repeating it

```bash
cd samoga_fixed_repaired
mvn clean package -DskipTests
python3 scripts/run_tuned_comparison.py --dataset /path/to/batch_task.csv \
  --tasks 500 --formula proposal --output ../results/my-rerun
```

Change `--tasks` and `--formula` for the other cases.
