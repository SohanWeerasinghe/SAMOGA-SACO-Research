# Figure Captions and Interpretation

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

## Figure 05 — Composite Fitness Distributions

**Caption:** Distribution of composite fitness values
across 30 seeds for each algorithm and workload size.

**Interpretation:** The distributions illustrate
run-to-run variation and overlap between algorithms.
They provide descriptive context for the paired
statistical comparisons but do not independently
establish statistical significance.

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

## Reporting Notes

The figure confidence intervals describe uncertainty
in individual algorithm means or generation-wise means.
They are not confidence intervals for paired
algorithm differences.

Statistical conclusions about composite-fitness
differences should refer to the paired tests and
confidence intervals reported in the statistical
analysis appendix.

Figure descriptions must remain consistent with
the actual plotted values and the implementation
of each evaluation metric.
