# Results and Discussion

## 1. Introduction

This chapter presents the experimental evaluation of three
genetic-algorithm parameter-control approaches implemented
within the SAMOGA scheduling framework: SHADE, FIXED,
and FITNESS_ADAPTIVE.

The evaluation examines composite scheduling fitness,
normalized makespan, resource-load imbalance, robustness,
and convergence across three Alibaba Cluster Trace 2018
derived workload sizes.

## 2. Experimental Configuration

Three workloads containing 100, 500, and 1,000 tasks
were evaluated using ten virtual machines.

Each algorithm was executed using 30 genetic-algorithm
seeds per workload, producing 270 experiment runs.

All configurations used a population of 20 individuals,
a maximum of 30 generations, and a budget of 200
objective-function evaluations per run.

The workload sampling seed was fixed at 2026.

The composite minimization objective assigned weights
of 0.40 to normalized makespan, 0.20 to RAM imbalance,
0.15 to storage imbalance, 0.15 to bandwidth imbalance,
and 0.10 to fairness.

## 3. Composite Fitness Results

| Tasks | SHADE | FIXED | FITNESS_ADAPTIVE |
|---|---:|---:|---:|
| 100 | 0.735862 | 0.725424 | 0.729292 |
| 500 | 0.638512 | 0.622493 | 0.633539 |
| 1000 | 0.624560 | 0.613054 | 0.601782 |

Figure 01 compares the mean composite fitness values.
Figure 05 illustrates the distributions across 30 seeds.

FIXED achieved the lowest observed mean composite fitness
for the 100-task and 500-task workloads.

FITNESS_ADAPTIVE achieved the lowest observed mean
composite fitness for the 1,000-task workload.

These descriptive rankings should not be interpreted
as statistically established algorithm superiority.


## Figure 01 — Composite Fitness Comparison

**Caption:** Mean composite scheduling fitness for
SHADE, FIXED, and FITNESS_ADAPTIVE across Alibaba-derived
workloads containing 100, 500, and 1,000 tasks.
Error bars represent 95% confidence intervals
for individual algorithm means across 30 seeds.
Lower values indicate better objective performance.

**Interpretation:** FIXED obtained the lowest observed
mean fitness at 100 and 500 tasks, whereas
FITNESS_ADAPTIVE obtained the lowest at 1,000 tasks.
However, none of the nine pairwise composite-fitness
comparisons was statistically significant after
Holm correction.

## Figure 05 — Composite Fitness Distributions

**Caption:** Distribution of composite fitness values
across 30 seeds for each algorithm and workload size.

**Interpretation:** The distributions illustrate
run-to-run variation and overlap between algorithms.
They provide descriptive context for the paired
statistical comparisons but do not independently
establish statistical significance.

## 4. Makespan Results

| Tasks | SHADE | FIXED | FITNESS_ADAPTIVE |
|---|---:|---:|---:|
| 100 | 1.578003 | 1.597267 | 1.594613 |
| 500 | 1.428087 | 1.405630 | 1.415000 |
| 1000 | 1.438130 | 1.414703 | 1.386817 |

Figure 02 presents the normalized makespan comparison.

SHADE achieved the lowest observed mean normalized
makespan at 100 tasks.

FIXED achieved the lowest at 500 tasks, while
FITNESS_ADAPTIVE achieved the lowest at 1,000 tasks.

These are descriptive observations; separate
statistical significance tests for makespan are
not established by the composite-fitness tests.


## Figure 02 — Normalized Makespan Comparison

**Caption:** Mean normalized makespan across three
workload sizes and three genetic-algorithm strategies.
Error bars represent 95% confidence intervals for
individual algorithm means across 30 seeds.
Lower values indicate shorter normalized makespan.

**Interpretation:** SHADE achieved the lowest observed
mean makespan at 100 tasks, FIXED at 500 tasks,
and FITNESS_ADAPTIVE at 1,000 tasks. These descriptive
rankings do not establish statistically significant
makespan differences.

## 5. Resource-Load Imbalance

Figure 03 compares RAM, storage, and bandwidth
load-imbalance measures.

The imbalance metrics describe variation in assigned
resource demand across virtual machines.

Storage and bandwidth requirements are proxy values
in the Alibaba-derived workloads, and therefore
their results should not be presented as directly
observed storage or network performance.

The objective does not guarantee strict
resource-capacity feasibility.


## Figure 03 — Resource-Load Imbalance

**Caption:** Comparison of RAM, storage, and bandwidth
load-imbalance measures across workload sizes and
algorithm configurations.

**Interpretation:** The figure describes how resource
demand was distributed among virtual machines.
Storage and bandwidth demand are proxy-derived
rather than direct Alibaba trace measurements.
The imbalance measures do not establish strict
capacity feasibility.

## 6. Robustness and Stability

Figure 04 compares the Rolling Stability Index (RSI).

| Tasks | SHADE | FIXED | FITNESS_ADAPTIVE |
|---|---:|---:|---:|
| 100 | 0.969697 | 0.969893 | 0.968240 |
| 500 | 0.981900 | 0.981203 | 0.980710 |
| 1000 | 0.984213 | 0.982983 | 0.982483 |

The observed RSI values were relatively close across
the three algorithms.

These measurements reflect the implemented
noise-based robustness evaluation rather than
real-world failure or availability guarantees.


## Figure 04 — Robustness Stability Index

**Caption:** Mean Robustness Stability Index (RSI)
for SHADE, FIXED, and FITNESS_ADAPTIVE across
the evaluated workloads, with 95% confidence
intervals for individual algorithm means.

**Interpretation:** RSI values were close across
algorithms. The measure reflects the implemented
noise-based robustness evaluation and should
not be interpreted as a real-world reliability
or service-availability guarantee.

## 7. Convergence Behaviour

Figure 06 presents mean recorded best fitness
across 30 seeds for each workload and algorithm.

Although the maximum generation setting was 30,
the recorded convergence histories contained
ten generations because the runs were constrained
by the 200-evaluation budget.

The curves should be interpreted as
budget-limited optimization trajectories.


## Figure 06 — Best-Fitness Convergence

**Caption:** Mean recorded best-so-far composite
fitness by generation for each algorithm and workload.
Shaded intervals represent 95% confidence intervals
for individual algorithm means across 30 seeds.

**Interpretation:** Each configuration recorded
ten generations because optimization was limited
to 200 objective evaluations. The curves therefore
represent budget-constrained convergence behaviour,
not unrestricted long-run convergence.

## 8. Statistical Analysis

Nine paired comparisons were performed:
three algorithm pairs for each of three workloads.

Paired t-tests and Wilcoxon signed-rank tests were
used to evaluate differences in composite fitness.

Shapiro-Wilk tests were applied to paired differences.
Holm correction was applied across the nine
comparisons for each family of statistical tests.

None of the nine comparisons was statistically
significant at alpha = 0.05 after Holm correction,
using either paired t-tests or Wilcoxon tests.

Unadjusted 95% confidence intervals for paired
mean differences also included zero.

The findings do not establish equivalence among
the algorithms; rather, the experiments did not
provide sufficient statistical evidence of a
pairwise composite-fitness advantage.


## 8.1 Detailed Statistical Results

The paired statistical comparisons are reported below.
Each comparison uses 30 matched random seeds.

A positive mean difference indicates that the first
algorithm obtained higher (worse) composite fitness
than the second algorithm.

Each comparison uses 30 matched genetic-algorithm seeds.
Lower composite fitness is better.

| Tasks | Comparison | Mean difference | 95% CI | Paired t p | Holm-adjusted t p | Wilcoxon p | Holm-adjusted Wilcoxon p |
|---|---|---:|---|---:|---:|---:|---:|
| 100 | SHADE − FIXED | +0.010438 | [-0.029444, +0.050320] | 0.596531 | 1.000000 | 0.298844 | 1.000000 |
| 100 | SHADE − ADAPTIVE | +0.006570 | [-0.030957, +0.044097] | 0.722883 | 1.000000 | 0.967674 | 1.000000 |
| 100 | ADAPTIVE − FIXED | +0.003868 | [-0.036685, +0.044421] | 0.846689 | 1.000000 | 0.685047 | 1.000000 |
| 500 | SHADE − FIXED | +0.016019 | [-0.016023, +0.048061] | 0.315006 | 1.000000 | 0.228553 | 1.000000 |
| 500 | SHADE − ADAPTIVE | +0.004973 | [-0.022629, +0.032575] | 0.715176 | 1.000000 | 0.529105 | 1.000000 |
| 500 | ADAPTIVE − FIXED | +0.011046 | [-0.013547, +0.035639] | 0.365880 | 1.000000 | 0.298844 | 1.000000 |
| 1000 | SHADE − FIXED | +0.011506 | [-0.009144, +0.032156] | 0.263778 | 1.000000 | 0.393050 | 1.000000 |
| 1000 | SHADE − ADAPTIVE | +0.022778 | [-0.006974, +0.052530] | 0.128236 | 1.000000 | 0.134735 | 1.000000 |
| 1000 | ADAPTIVE − FIXED | -0.011272 | [-0.031483, +0.008939] | 0.263359 | 1.000000 | 0.152850 | 1.000000 |

All nine Holm-adjusted paired t-test p-values were
greater than or equal to 0.05. The corresponding
Holm-adjusted Wilcoxon results also did not reach
statistical significance.

The reported confidence intervals are unadjusted
95% confidence intervals for paired mean differences.

These results do not establish equivalence. Instead,
the available evidence does not support a statistically
significant pairwise difference in composite fitness
under the evaluated experimental conditions.

## 8.2 Interpretation of Statistical Uncertainty

Although FIXED achieved the lowest mean fitness for
100 and 500 tasks, and FITNESS_ADAPTIVE achieved the
lowest mean fitness for 1,000 tasks, the observed
differences must be interpreted alongside their
variability across seeds.

A lower sample mean does not automatically imply that
an algorithm is consistently superior.

The absence of statistical significance may reflect
small underlying effects, variability between runs,
limited statistical power, or a combination of these.

Additional experiments would be required to distinguish
these possibilities.

## 8.3 Implications for Adaptive Scheduling

The experimental findings indicate that fitness-based
parameter adaptation and SHADE-style success-history
adaptation can produce different descriptive scheduling
outcomes compared with fixed operator probabilities.

However, these experiments did not establish that
either adaptive approach provides a statistically
significant composite-fitness advantage over FIXED.

Consequently, the results should be presented as a
comparative evaluation of three implemented parameter
control strategies, rather than definitive evidence
that adaptive control improves scheduling quality.

## 9. Discussion

The observed results suggest that the relative
descriptive performance of the tested algorithms
varied with workload size.

FIXED obtained the lowest mean composite fitness
for smaller workloads, whereas FITNESS_ADAPTIVE
obtained the lowest mean at 1,000 tasks.

However, the observed differences were not
statistically significant after correction
for multiple comparisons.

The results therefore support a cautious
interpretation: parameter adaptation produced
different optimization trajectories, but no
statistically confirmed composite-fitness
improvement was demonstrated under the tested
conditions.

## 10. Limitations

The experimental evaluation has several limitations.

First, the scheduling objective balances assigned
resource demand but does not strictly enforce
all virtual-machine capacity constraints.

Second, storage and bandwidth task requirements
are proxies rather than direct Alibaba trace
measurements.

Third, the sampled tasks do not preserve all
original workload dependency relationships.

Fourth, the optimization budget was limited to
200 evaluations per run, restricting the
length of convergence trajectories.

Finally, the results are specific to the tested
workloads, objective weights, VM configuration,
and sampling procedure.

## 11. Chapter Summary

The experimental study compared three parameter-control
approaches across 270 runs using Alibaba-derived workloads.

The algorithms exhibited different descriptive fitness
and makespan rankings across workload sizes.

Nevertheless, the paired statistical analyses
identified no significant composite-fitness
differences after Holm correction.

Further research should consider larger evaluation
budgets, additional workload samples, explicit
capacity-feasibility constraints, and independent
workload datasets.
