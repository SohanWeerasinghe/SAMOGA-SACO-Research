# Equal-tuning comparison (20 December 2026)

The default-settings study compares SHADE with a fixed GA whose mutation rate
(MR) was never tuned. This comparison gives every GA mode the same tuning effort.

## Method

1. **Tuning:** 6 settings per mode on a separate Alibaba sample (sample seed 2027,
   GA seeds 101 to 110). The setting with the lowest mean fitness was chosen.
   - Fixed GA: MR 0.001, 0.002, 0.005, 0.01, 0.02, 0.05
   - SHADE: memory size 10 or 20, with MR spread 0.01, 0.03 or 0.1
   - Fitness-adaptive: MR range [0.01, 0.10] multiplied by 0.05, 0.1, 0.2, 0.5, 1, 2
2. **Test:** sample seed 2026, GA seeds 1 to 30, the same as the default-settings study.
3. 1,000 tasks, 10 heterogeneous VMs, capacity enforced, population 20 and exactly
   10,000 evaluations per run. No capacity violations.

Chosen settings: fixed GA MR 0.01; SHADE memory 20 and spread 0.01;
fitness-adaptive factor 0.05 (the edge of its range).

## Results on the test sample (mean of 30 seeds, lower is better)

| Comparison | Mean fitness | Seeds won | Holm-corrected p (t-test / Wilcoxon) |
|---|---|---|---|
| SHADE vs fixed GA | 0.5217 vs 0.5239 | 19 vs 11 | 0.055 / 0.070, not significant |
| SHADE vs fitness-adaptive | 0.5217 vs 0.5274 | 23 vs 7 | 0.004 / 0.002 |
| Fixed GA vs fitness-adaptive | 0.5239 vs 0.5274 | 20 vs 10 | 0.035 / 0.062, borderline |

Range of mean fitness across the 6 settings: SHADE 0.009, fixed GA 0.031,
fitness-adaptive 0.052.

Simple baselines with the same capacity rule: Round-Robin 1.171 and Min-Min 0.780
(makespan 2.498 and 1.643). Min-Min places short tasks first and leaves the longest
ones until last, which makes its makespan long on this workload.

## Limits

* One test sample, one problem size and one set of objective weights.
* The crossover rate was not tuned for any mode.
* Tuning used 10 seeds, and the best settings were very close to each other.

## Files

* `results.csv`: every test run. The `role` column marks tuned, default and
  other settings (`post-hoc sensitivity`, not used for choosing).
* `paired_tests.csv`: paired t-test and Wilcoxon results.

The tuned fixed GA can be re-run with `--algorithm fixed --mr 0.01`. The SHADE
memory size, MR spread and fitness-adaptive factor are not command-line options in
this repository, so those runs need a modified build. The Round-Robin and Min-Min
baselines with the capacity rule also came from that build.
