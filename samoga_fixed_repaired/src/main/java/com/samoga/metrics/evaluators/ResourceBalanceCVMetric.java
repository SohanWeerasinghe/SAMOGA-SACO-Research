package com.samoga.metrics.evaluators;

import com.samoga.encoder.DecimalEncoder;

/**
 * Resource balance as a coefficient of variation (CV), computed separately for
 * RAM, storage and bandwidth:
 *
 *   CV(resource) = stdDev(load per VM) / mean(load per VM)
 *
 * 0 means every VM carries the same load; larger values mean more imbalance.
 */
public class ResourceBalanceCVMetric {

    public static class CVResult {
        public final double ramCV;
        public final double storageCV;
        public final double bandwidthCV;
        /** Mean of the three resource CVs - single summary value for tables */
        public final double meanCV;

        public CVResult(double ram, double storage, double bw) {
            this.ramCV       = ram;
            this.storageCV   = storage;
            this.bandwidthCV = bw;
            this.meanCV      = (ram + storage + bw) / 3.0;
        }

        @Override
        public String toString() {
            return String.format(
                "RAM-CV=%.4f  Storage-CV=%.4f  BW-CV=%.4f  Mean-CV=%.4f",
                ramCV, storageCV, bandwidthCV, meanCV);
        }
    }

    /**
     * Compute CV for all three resource dimensions simultaneously.
     *
     * @param schedule     task→VM assignment
     * @param taskRamMb    RAM demand per task (MB)
     * @param taskStorageMb storage demand per task (MB)
     * @param taskBwMbps   bandwidth demand per task (Mbps)
     * @param numVms       number of VMs
     * @return CVResult containing CV for each resource and their mean
     */
    public static CVResult compute(DecimalEncoder schedule,
                                    double[]        taskRamMb,
                                    double[]        taskStorageMb,
                                    double[]        taskBwMbps,
                                    int             numVms) {
        int numTasks = schedule.getNumTasks();

        double[] vmRamLoad     = new double[numVms];
        double[] vmStorageLoad = new double[numVms];
        double[] vmBwLoad      = new double[numVms];

        for (int t = 0; t < numTasks; t++) {
            int vm = schedule.getVmForTask(t);
            vmRamLoad[vm]     += taskRamMb[t];
            vmStorageLoad[vm] += taskStorageMb[t];
            vmBwLoad[vm]      += taskBwMbps[t];
        }

        return new CVResult(
            coefficientOfVariation(vmRamLoad),
            coefficientOfVariation(vmStorageLoad),
            coefficientOfVariation(vmBwLoad)
        );
    }

    /**
     * Compute CV from a raw int[] chromosome.
     */
    public static CVResult compute(int[]    chromosome,
                                    double[] taskRamMb,
                                    double[] taskStorageMb,
                                    double[] taskBwMbps,
                                    int      numVms) {
        double[] vmRamLoad = new double[numVms];
        double[] vmStoLoad = new double[numVms];
        double[] vmBwLoad  = new double[numVms];

        for (int t = 0; t < chromosome.length; t++) {
            vmRamLoad[chromosome[t]] += taskRamMb[t];
            vmStoLoad[chromosome[t]] += taskStorageMb[t];
            vmBwLoad[chromosome[t]]  += taskBwMbps[t];
        }
        return new CVResult(
            coefficientOfVariation(vmRamLoad),
            coefficientOfVariation(vmStoLoad),
            coefficientOfVariation(vmBwLoad)
        );
    }

    // Metric 2a - BW-CV standalone

    /**
     * Bandwidth CV on its own: stdDev(Mbps load per VM) / mean(Mbps load per VM).
     *
     * @param schedule   task to VM assignment
     * @param taskBwMbps bandwidth demand per task in Mbps
     * @param numVms     number of VMs
     * @return BW-CV, 0 or more; 0 means perfectly balanced
     */
    public static double computeBwCV(DecimalEncoder schedule,
                                      double[]        taskBwMbps,
                                      int             numVms) {
        double[] vmBwLoad = new double[numVms];
        int numTasks = schedule.getNumTasks();
        for (int t = 0; t < numTasks; t++) {
            vmBwLoad[schedule.getVmForTask(t)] += taskBwMbps[t];
        }
        return coefficientOfVariation(vmBwLoad);
    }

    /**
     * Compute BW-CV from a raw int[] chromosome (for baselines).
     *
     * @param chromosome raw task→VM array
     * @param taskBwMbps bandwidth demand per task in Mbps
     * @param numVms     number of VMs
     * @return BW-CV ∈ [0, ∞)
     */
    public static double computeBwCV(int[]    chromosome,
                                      double[] taskBwMbps,
                                      int      numVms) {
        double[] vmBwLoad = new double[numVms];
        for (int t = 0; t < chromosome.length; t++) {
            vmBwLoad[chromosome[t]] += taskBwMbps[t];
        }
        return coefficientOfVariation(vmBwLoad);
    }

    /**
     * CV = stdDev / mean.
     * Returns 0 if all values are zero (perfectly balanced at zero).
     */
    public static double coefficientOfVariation(double[] values) {
        if (values == null || values.length == 0) return 0;

        double sum = 0;
        for (double v : values) sum += v;
        double mean = sum / values.length;
        if (mean == 0) return 0;

        double variance = 0;
        for (double v : values) variance += (v - mean) * (v - mean);
        variance /= values.length;

        return Math.sqrt(variance) / mean;
    }
}
