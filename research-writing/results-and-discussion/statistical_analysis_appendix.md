# Statistical Analysis Appendix

## Paired Composite-Fitness Comparisons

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

## Normality Diagnostics

| Tasks | Comparison | Shapiro-Wilk p |
|---|---|---:|
| 100 | SHADE − FIXED | 0.150038 |
| 100 | SHADE − ADAPTIVE | 0.661421 |
| 100 | ADAPTIVE − FIXED | 0.438679 |
| 500 | SHADE − FIXED | 0.091653 |
| 500 | SHADE − ADAPTIVE | 0.358141 |
| 500 | ADAPTIVE − FIXED | 0.655409 |
| 1000 | SHADE − FIXED | 0.408115 |
| 1000 | SHADE − ADAPTIVE | 0.449070 |
| 1000 | ADAPTIVE − FIXED | 0.065712 |

## Interpretation

All nine comparisons were non-significant at alpha = 0.05 after Holm correction for both paired t-tests and Wilcoxon signed-rank tests.

The confidence intervals shown are unadjusted 95% paired-mean confidence intervals.

These findings do not demonstrate equivalence between algorithms.

Holm correction was applied separately across the nine paired t-tests and the nine Wilcoxon tests.

## Source

`experiments/alibaba-research-figures/statistical_results.csv`
