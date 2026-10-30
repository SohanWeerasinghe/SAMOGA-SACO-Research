package com.samoga.metrics.evaluators;

import com.samoga.encoder.DecimalEncoder;

/**
 * Metric 3 — Deadline Violation Rate (DVR)
 *
 * The fraction of VMs whose accumulated finish time exceeds a defined deadline.
 * Expressed as a percentage (0–100%).
 *
 * Deadline definition:
 *   The deadline is set as a multiple of the theoretical minimum makespan:
 *     deadline = referenceMinimum × deadlineMultiplier
 *
 *   Typical multiplier: 1.5 (tasks must finish within 1.5× the ideal time)
 *   A tighter multiplier (e.g. 1.2) makes the metric harder to satisfy.
 *
 * Formula:
 *   DVR = (number of VMs with finishTime > deadline) / totalVMs × 100%
 *
 * Why it's in the thesis:
 *   Proves Gap 1 and Gap 4. A schedule with good makespan can still have high
 *   DVR if a few VMs are massively overloaded (long tail). SAMOGA's fairness
 *   mechanism (anti-starvation aging) reduces the chance of any single VM
 *   accumulating too much work. Under noise (Gap 4), DVR increases for all
 *   algorithms — the percentage point increase is the Gap 4 stability metric.
 *
 * How to use in the thesis table:
 *   Report DVR_clean (no noise) and DVR_noisy (mean over 30 trials ±10% noise).
 *   DVR_pp_increase = DVR_noisy - DVR_clean (percentage point increase).
 */
public class DeadlineViolationMetric {

    /** Default deadline multiplier: 1.5× theoretical minimum makespan */
    public static final double DEFAULT_MULTIPLIER = 1.5;

    public static class DVRResult {
        /** Fraction of VMs that exceeded the deadline [0, 1] */
        public final double violationRate;
        /** As percentage [0, 100] */
        public final double violationPct;
        /** The absolute deadline used (seconds) */
        public final double deadline;
        /** Number of VMs that violated */
        public final int    violatingVms;
        /** Total VMs */
        public final int    totalVms;

        public DVRResult(double rate, double deadline, int violating, int total) {
            this.violationRate = rate;
            this.violationPct  = rate * 100.0;
            this.deadline      = deadline;
            this.violatingVms  = violating;
            this.totalVms      = total;
        }

        @Override
        public String toString() {
            return String.format(
                "DVR=%.2f%%  (%d/%d VMs exceeded deadline=%.2fs)",
                violationPct, violatingVms, totalVms, deadline);
        }
    }

    /**
     * Compute DVR using the default deadline multiplier (1.5×).
     *
     * @param schedule   task→VM assignment
     * @param taskLength task lengths in MI
     * @param vmMips     VM MIPS capacities
     * @param numVms     number of VMs
     */
    public static DVRResult compute(DecimalEncoder schedule,
                                     long[]          taskLength,
                                     double[]         vmMips,
                                     int              numVms) {
        return compute(schedule, taskLength, vmMips, numVms, DEFAULT_MULTIPLIER);
    }

    /**
     * Compute DVR with a custom deadline multiplier.
     *
     * @param deadlineMultiplier multiplier applied to the reference makespan
     */
    public static DVRResult compute(DecimalEncoder schedule,
                                     long[]          taskLength,
                                     double[]         vmMips,
                                     int              numVms,
                                     double           deadlineMultiplier) {
        int numTasks = schedule.getNumTasks();
        double[] vmFinishTime = new double[numVms];

        for (int t = 0; t < numTasks; t++) {
            int vm = schedule.getVmForTask(t);
            vmFinishTime[vm] += (double) taskLength[t] / vmMips[vm];
        }

        double refMakespan = MakespanMetric.referenceMinimum(taskLength, vmMips);
        double deadline    = refMakespan * deadlineMultiplier;

        int violations = 0;
        for (double ft : vmFinishTime) if (ft > deadline) violations++;

        double rate = (double) violations / numVms;
        return new DVRResult(rate, deadline, violations, numVms);
    }

    /**
     * Compute DVR from a raw int[] chromosome (for baselines).
     */
    public static DVRResult compute(int[]    chromosome,
                                     long[]   taskLength,
                                     double[] vmMips,
                                     int      numVms,
                                     double   deadlineMultiplier) {
        double[] vmFinishTime = new double[numVms];
        for (int t = 0; t < chromosome.length; t++) {
            vmFinishTime[chromosome[t]] += (double) taskLength[t] / vmMips[chromosome[t]];
        }

        double refMakespan = MakespanMetric.referenceMinimum(taskLength, vmMips);
        double deadline    = refMakespan * deadlineMultiplier;

        int violations = 0;
        for (double ft : vmFinishTime) if (ft > deadline) violations++;

        double rate = (double) violations / numVms;
        return new DVRResult(rate, deadline, violations, numVms);
    }

    /**
     * Percentage-point increase in DVR under noise.
     * Used for Gap 4 (Deployment Reality Gap).
     *
     *   dvr_pp_increase = dvr_noisy_mean - dvr_clean
     *
     * A positive value means the schedule degrades under noise.
     * SAMOGA should have a lower pp_increase than baselines
     * due to the fairness mechanism distributing load more evenly.
     */
    public static double percentagePointIncrease(double dvrClean, double dvrNoisyMean) {
        return (dvrNoisyMean - dvrClean) * 100.0;  // convert to pp
    }
}
