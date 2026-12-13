package com.samoga.metrics.evaluators;

import com.samoga.encoder.DecimalEncoder;

/**
 * Canonical scalarized schedule evaluator. Tasks execute serially on each VM.
 * CPU time is task length (MI) / VM capacity (MIPS). taskMips is retained for
 * source compatibility, but is not an execution-time input in this model.
 * Other resource terms are CVs of summed assigned demands (optionally divided
 * by VM capacity for heterogeneous fleets). Capacity feasibility is enforced
 * separately, by restricting which VMs a task may be assigned to
 * ({@link com.samoga.engine.CapacityModel}). Fairness means task-count balance across VMs.
 * Lower is better; normalized makespan and CVs can exceed one.
 */
public class CompositeFitnessMetric {

    // ── Default weights (must sum to 1.0) ────────────────────────────────────
    public static final double W_CPU      = 0.40;
    public static final double W_RAM      = 0.20;
    public static final double W_STORAGE  = 0.15;
    public static final double W_BANDWIDTH= 0.15;
    public static final double W_FAIRNESS = 0.10;

    public static class FitnessBreakdown {
        public double normMakespan;
        public double makespanSeconds;
        public double referenceMakespan;
        public double ramCV;
        public double storageCV;
        public double bwCV;
        public double fairnessPenalty;
        public double composite;
        /** Weights used */
        public double wCpu, wRam, wSto, wBw, wFair;

        @Override
        public String toString() {
            return String.format(
                "Composite=%.6f  [Makespan=%.4f(×%.2f)  RAM-CV=%.4f(×%.2f)  " +
                "Stor-CV=%.4f(×%.2f)  BW-CV=%.4f(×%.2f)  Fair=%.4f(×%.2f)]",
                composite,
                normMakespan, wCpu, ramCV, wRam,
                storageCV, wSto, bwCV, wBw, fairnessPenalty, wFair);
        }
    }

    /**
     * Compute composite fitness with default weights.
     *
     * @param schedule      task→VM assignment
     * @param taskMips      task CPU demands in MIPS
     * @param taskRamMb     task RAM demands in MB
     * @param taskStorageMb task storage demands in MB
     * @param taskBwMbps    task bandwidth demands in Mbps
     * @param taskLength    task lengths in MI
     * @param vmMips        VM MIPS capacities
     * @param numVms        number of VMs
     * @return composite fitness score (lower = better)
     */
    public static double compute(DecimalEncoder schedule,
                                  double[]        taskMips,
                                  double[]        taskRamMb,
                                  double[]        taskStorageMb,
                                  double[]        taskBwMbps,
                                  long[]          taskLength,
                                  double[]         vmMips,
                                  int             numVms) {
        return computeDetailed(schedule, taskMips, taskRamMb, taskStorageMb,
                taskBwMbps, taskLength, vmMips, numVms,
                W_CPU, W_RAM, W_STORAGE, W_BANDWIDTH, W_FAIRNESS).composite;
    }

    /**
     * Compute composite fitness with CUSTOM weights.
     * Weights must sum to 1.0.
     */
    public static double compute(DecimalEncoder schedule,
                                  double[]        taskMips,
                                  double[]        taskRamMb,
                                  double[]        taskStorageMb,
                                  double[]        taskBwMbps,
                                  long[]          taskLength,
                                  double[]         vmMips,
                                  int             numVms,
                                  double wCpu, double wRam,
                                  double wSto,  double wBw, double wFair) {
        return computeDetailed(schedule, taskMips, taskRamMb, taskStorageMb,
                taskBwMbps, taskLength, vmMips, numVms,
                wCpu, wRam, wSto, wBw, wFair).composite;
    }

    /**
     * Full detailed breakdown — used for the thesis metrics table and
     * for the convergence CSV output.
     */
    public static FitnessBreakdown computeDetailed(
            DecimalEncoder schedule,
            double[]        taskMips,
            double[]        taskRamMb,
            double[]        taskStorageMb,
            double[]        taskBwMbps,
            long[]          taskLength,
            double[]         vmMips,
            int             numVms,
            double wCpu, double wRam,
            double wSto,  double wBw, double wFair) {

        return computeDetailed(schedule.getChromosome(), taskRamMb, taskStorageMb,
                taskBwMbps, taskLength, vmMips, numVms, null,
                wCpu, wRam, wSto, wBw, wFair);
    }

    /** Execution scales multiply task durations; the clean reference stays fixed. */
    public static FitnessBreakdown computeDetailed(int[] chromosome,
            double[] taskRamMb, double[] taskStorageMb, double[] taskBwMbps,
            long[] taskLength, double[] vmMips, int numVms, double[] executionScales,
            double wCpu, double wRam, double wSto, double wBw, double wFair) {
        return computeDetailed(chromosome, taskRamMb, taskStorageMb, taskBwMbps,
                taskLength, vmMips, numVms, executionScales, null, null, null,
                wCpu, wRam, wSto, wBw, wFair);
    }

    /**
     * As above. When the three VM capacity arrays are given (heterogeneous VMs),
     * the RAM/storage/bandwidth balance terms are the CV of each VM's assigned
     * demand <em>divided by its capacity</em>, so a VM twice as large is expected
     * to carry twice the load. With equal capacities this is mathematically the
     * same CV as the raw one. Pass null to use raw assigned demand.
     */
    public static FitnessBreakdown computeDetailed(int[] chromosome,
            double[] taskRamMb, double[] taskStorageMb, double[] taskBwMbps,
            long[] taskLength, double[] vmMips, int numVms, double[] executionScales,
            double[] vmRamCap, double[] vmStorageCap, double[] vmBwCap,
            double wCpu, double wRam, double wSto, double wBw, double wFair) {
        validateWeights(wCpu, wRam, wSto, wBw, wFair);
        boolean normalize = vmRamCap != null || vmStorageCap != null || vmBwCap != null;
        if (normalize) {
            if (vmRamCap == null || vmStorageCap == null || vmBwCap == null
                    || vmRamCap.length != numVms || vmStorageCap.length != numVms
                    || vmBwCap.length != numVms)
                throw new IllegalArgumentException("All three VM capacity arrays must match numVms");
            for (int v = 0; v < numVms; v++)
                if (!(vmRamCap[v] > 0) || !(vmStorageCap[v] > 0) || !(vmBwCap[v] > 0)
                        || !Double.isFinite(vmRamCap[v]) || !Double.isFinite(vmStorageCap[v])
                        || !Double.isFinite(vmBwCap[v]))
                    throw new IllegalArgumentException("VM capacities must be finite and positive");
        }
        int n = chromosome.length;
        if (numVms <= 0 || vmMips.length != numVms || taskLength.length != n
                || taskRamMb.length != n || taskStorageMb.length != n || taskBwMbps.length != n
                || (executionScales != null && executionScales.length != n))
            throw new IllegalArgumentException("Task/VM array dimensions must match");
        for (double mips : vmMips)
            if (!Double.isFinite(mips) || mips <= 0)
                throw new IllegalArgumentException("VM MIPS must be finite and positive");
        double[] vmFinish  = new double[numVms];
        double[] vmRamLoad = new double[numVms];
        double[] vmStoLoad = new double[numVms];
        double[] vmBwLoad  = new double[numVms];

        for (int t = 0; t < n; t++) {
            int vm = chromosome[t];
            if (vm < 0 || vm >= numVms || taskLength[t] < 0)
                throw new IllegalArgumentException("Invalid assignment or task length");
            double scale = executionScales == null ? 1.0 : executionScales[t];
            if (!Double.isFinite(scale) || scale <= 0)
                throw new IllegalArgumentException("Execution scales must be finite and positive");
            validateDemand(taskRamMb[t]);
            validateDemand(taskStorageMb[t]);
            validateDemand(taskBwMbps[t]);
            vmFinish[vm]  += (double) taskLength[t] / vmMips[vm] * scale;
            vmRamLoad[vm] += taskRamMb[t];
            vmStoLoad[vm] += taskStorageMb[t];
            vmBwLoad[vm]  += taskBwMbps[t];
        }

        if (normalize) {
            for (int v = 0; v < numVms; v++) {
                vmRamLoad[v] /= vmRamCap[v];
                vmStoLoad[v] /= vmStorageCap[v];
                vmBwLoad[v]  /= vmBwCap[v];
            }
        }

        // Sub-objectives
        double makespan   = 0; for (double v : vmFinish) if (v > makespan) makespan = v;
        double refMs      = MakespanMetric.referenceMinimum(taskLength, vmMips);
        double normMs     = makespan / Math.max(refMs, 1e-9);

        double ramCV      = ResourceBalanceCVMetric.coefficientOfVariation(vmRamLoad);
        double stoCV      = ResourceBalanceCVMetric.coefficientOfVariation(vmStoLoad);
        double bwCV       = ResourceBalanceCVMetric.coefficientOfVariation(vmBwLoad);

        double jfi        = JainFairnessMetric.jainFormula(
                taskCountArray(chromosome, numVms));
        double fairPenalty= 1.0 - jfi;

        FitnessBreakdown bd = new FitnessBreakdown();
        bd.normMakespan    = normMs;
        bd.makespanSeconds = makespan;
        bd.referenceMakespan = refMs;
        bd.ramCV           = ramCV;
        bd.storageCV       = stoCV;
        bd.bwCV            = bwCV;
        bd.fairnessPenalty = fairPenalty;
        bd.wCpu = wCpu; bd.wRam = wRam; bd.wSto = wSto; bd.wBw = wBw; bd.wFair = wFair;
        bd.composite = wCpu * normMs + wRam * ramCV + wSto * stoCV
                     + wBw  * bwCV   + wFair * fairPenalty;
        return bd;
    }

    /**
     * Compute composite for a raw int[] chromosome (baselines).
     */
    public static double compute(int[]    chromosome,
                                  double[] taskRamMb,
                                  double[] taskStorageMb,
                                  double[] taskBwMbps,
                                  long[]   taskLength,
                                  double[] vmMips,
                                  int      numVms) {
        return computeDetailed(chromosome, taskRamMb, taskStorageMb, taskBwMbps,
                taskLength, vmMips, numVms, null,
                W_CPU, W_RAM, W_STORAGE, W_BANDWIDTH, W_FAIRNESS).composite;
    }

    public static void validateWeights(double... weights) {
        if (weights.length != 5) throw new IllegalArgumentException("Five weights required");
        double sum = 0;
        for (double weight : weights) {
            if (!Double.isFinite(weight) || weight < 0)
                throw new IllegalArgumentException("Weights must be finite and nonnegative");
            sum += weight;
        }
        if (Math.abs(sum - 1.0) > 1e-9)
            throw new IllegalArgumentException("Weights must sum to one");
    }

    private static void validateDemand(double demand) {
        if (!Double.isFinite(demand) || demand < 0)
            throw new IllegalArgumentException("Resource demands must be finite and nonnegative");
    }

    private static double[] taskCountArray(int[] chrom, int numVms) {
        double[] tpv = new double[numVms];
        for (int vm : chrom) tpv[vm]++;
        return tpv;
    }
}
