package com.samoga.metrics.evaluators;

import com.samoga.encoder.DecimalEncoder;

/**
 * Deadline violation rate (DVR): the share of VMs whose finish time is past a
 * deadline, as a percentage.
 *
 *   deadline = referenceMinimum * deadlineMultiplier   (1.5 by default)
 *   DVR = (VMs with finishTime > deadline) / totalVMs * 100
 *
 * A schedule with a good makespan can still have a high DVR if a few VMs are
 * overloaded. Under noise, report DVR with and without noise and the
 * difference in percentage points.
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
