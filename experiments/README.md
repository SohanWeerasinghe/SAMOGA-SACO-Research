# Synthetic experiments (31 October 2026)

These small synthetic runs (30 or 50 tasks, 10 VMs, 30 seeds) are kept as a record
of earlier work. They are **not** the final results.

* They were run through SACO with an earlier SAMOGA build. In that build, SHADE
  drew one crossover and mutation rate per generation. The current version draws
  them for each offspring.
* In these runs SHADE did not beat the fixed GA. It was significantly worse on
  fitness in the baseline and mixed-contention sets, and not significantly
  different in the other two (`cross-workload-analysis-v1/paired-significance-holm.csv`).
* They have not been re-run with the current version.

The current results are in [../results](../results/README.md).
