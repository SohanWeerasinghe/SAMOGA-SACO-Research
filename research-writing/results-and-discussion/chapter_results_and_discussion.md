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

## 7. Convergence Behaviour

Figure 06 presents mean recorded best fitness
across 30 seeds for each workload and algorithm.

Although the maximum generation setting was 30,
the recorded convergence histories contained
ten generations because the runs were constrained
by the 200-evaluation budget.

The curves should be interpreted as
budget-limited optimization trajectories.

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
