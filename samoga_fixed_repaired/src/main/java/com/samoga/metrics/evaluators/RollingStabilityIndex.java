package com.samoga.metrics.evaluators;

import com.samoga.encoder.DecimalEncoder;

import java.util.Random;

/** Fixed-schedule sensitivity to independent uniform task-duration noise.
 * RSI = max(0, 1 - population standard deviation / mean fitness).
 * This is a descriptive sensitivity measure, not evidence of deployability.
 * The clean workload reference and configured objective weights stay fixed.
 */
public class RollingStabilityIndex {

    /** Default noise level: ±10% perturbation of task durations */
    public static final double DEFAULT_NOISE = 0.10;

    /** Default number of Monte Carlo trials */
    public static final int DEFAULT_TRIALS = 30;

    /** Legacy illustrative threshold; not a validated deployment criterion */
    public static final double ROBUST_THRESHOLD = 0.90;

    public static class RSIResult {
        public final double rsi;
        public final double meanFitnessNoisy;
        public final double stdDevFitnessNoisy;
        public final double cleanFitness;
        /** (mean_noisy - clean) / clean × 100 - positive = worse under noise */
        public final double relativeDegradationPct;
        public final int    trials;
        public final double noiseLevel;
        public final double[] trialFitnesses;  // raw per-trial values for CSV export

        public RSIResult(double rsi, double mean, double std, double clean,
                          int trials, double noise, double[] rawFits) {
            this.rsi                   = rsi;
            this.meanFitnessNoisy      = mean;
            this.stdDevFitnessNoisy    = std;
            this.cleanFitness          = clean;
            this.relativeDegradationPct= clean == 0 ? 0 : (mean - clean) / clean * 100.0;
            this.trials                = trials;
            this.noiseLevel            = noise;
            this.trialFitnesses        = rawFits;
        }

        public boolean isRobust() { return rsi >= ROBUST_THRESHOLD; }

        @Override
        public String toString() {
            return String.format(
                "RSI=%.4f  [μ_noisy=%.6f  σ=%.6f  clean=%.6f  degrad=%+.2f%%  %s]",
                rsi, meanFitnessNoisy, stdDevFitnessNoisy, cleanFitness,
                relativeDegradationPct, isRobust() ? "ABOVE_LEGACY_THRESHOLD" : "BELOW_LEGACY_THRESHOLD");
        }
    }

    /**
     * Compute RSI using default noise (±10%) and 30 trials.
     *
     * @param schedule      the schedule to stress-test
     * @param taskMips      baseline (clean) task CPU demands
     * @param taskRamMb     task RAM demands
     * @param taskStorageMb task storage demands
     * @param taskBwMbps    task bandwidth demands
     * @param taskLength    task lengths in MI
     * @param vmMips        VM MIPS capacities
     * @param numVms        number of VMs
     */
    public static RSIResult compute(DecimalEncoder schedule,
                                     double[]        taskMips,
                                     double[]        taskRamMb,
                                     double[]        taskStorageMb,
                                     double[]        taskBwMbps,
                                     long[]          taskLength,
                                     double[]         vmMips,
                                     int             numVms) {
        return compute(schedule, taskMips, taskRamMb, taskStorageMb,
                taskBwMbps, taskLength, vmMips, numVms,
                DEFAULT_NOISE, DEFAULT_TRIALS);
    }

    /**
     * Compute RSI with custom noise level and trial count.
     *
     * @param noiseLevel fraction of task duration to perturb, e.g. 0.10 = ±10%
     * @param trials     number of Monte Carlo trials (recommend ≥ 30)
     */
    public static RSIResult compute(DecimalEncoder schedule,
                                     double[]        taskMips,
                                     double[]        taskRamMb,
                                     double[]        taskStorageMb,
                                     double[]        taskBwMbps,
                                     long[]          taskLength,
                                     double[]         vmMips,
                                     int             numVms,
                                     double          noiseLevel,
                                     int             trials) {
        return compute(schedule.getChromosome(), taskMips, taskRamMb, taskStorageMb,
                taskBwMbps, taskLength, vmMips, numVms, noiseLevel, trials);
    }

    /**
     * Compute RSI for a raw int[] chromosome (for baselines).
     */
    public static RSIResult compute(int[]    chromosome,
                                     double[] taskMips,
                                     double[] taskRamMb,
                                     double[] taskStorageMb,
                                     double[] taskBwMbps,
                                     long[]   taskLength,
                                     double[] vmMips,
                                     int      numVms,
                                     double   noiseLevel,
                                     int      trials) {
        return compute(chromosome, taskRamMb, taskStorageMb, taskBwMbps,
                taskLength, vmMips, numVms, noiseLevel, trials, 2024L,
                CompositeFitnessMetric.W_CPU, CompositeFitnessMetric.W_RAM,
                CompositeFitnessMetric.W_STORAGE, CompositeFitnessMetric.W_BANDWIDTH,
                CompositeFitnessMetric.W_FAIRNESS);
    }

    /** Seeded, weighted canonical evaluation used by the optimizer and SACO. */
    public static RSIResult compute(int[] chromosome, double[] taskRamMb,
            double[] taskStorageMb, double[] taskBwMbps, long[] taskLength,
            double[] vmMips, int numVms, double noiseLevel, int trials, long seed,
            double wCpu, double wRam, double wSto, double wBw, double wFair) {
        return compute(chromosome, taskRamMb, taskStorageMb, taskBwMbps, taskLength,
                vmMips, numVms, noiseLevel, trials, seed, null, null, null,
                wCpu, wRam, wSto, wBw, wFair);
    }

    /** As above, with optional VM capacities for capacity-normalized balance terms. */
    public static RSIResult compute(int[] chromosome, double[] taskRamMb,
            double[] taskStorageMb, double[] taskBwMbps, long[] taskLength,
            double[] vmMips, int numVms, double noiseLevel, int trials, long seed,
            double[] vmRamCap, double[] vmStorageCap, double[] vmBwCap,
            double wCpu, double wRam, double wSto, double wBw, double wFair) {
        return compute(chromosome, taskRamMb, taskStorageMb, taskBwMbps, taskLength, vmMips, numVms,
                noiseLevel, trials, seed, vmRamCap, vmStorageCap, vmBwCap, null,
                wCpu, wRam, wSto, wBw, wFair);
    }

    /** As above, with CPU balance. {@code cpu} may be null when cores are not known. */
    public static RSIResult compute(int[] chromosome, double[] taskRamMb,
            double[] taskStorageMb, double[] taskBwMbps, long[] taskLength,
            double[] vmMips, int numVms, double noiseLevel, int trials, long seed,
            double[] vmRamCap, double[] vmStorageCap, double[] vmBwCap,
            CompositeFitnessMetric.CpuBalance cpu,
            double wCpu, double wRam, double wSto, double wBw, double wFair) {
        if (!Double.isFinite(noiseLevel) || noiseLevel < 0 || noiseLevel >= 1 || trials < 2)
            throw new IllegalArgumentException("Noise must be in [0,1) and trials >= 2");
        double clean = CompositeFitnessMetric.computeDetailed(chromosome, taskRamMb,
                taskStorageMb, taskBwMbps, taskLength, vmMips, numVms, null,
                vmRamCap, vmStorageCap, vmBwCap, cpu,
                wCpu, wRam, wSto, wBw, wFair).composite;
        Random rng = new Random(seed);
        double[] scales = new double[chromosome.length];
        double[] fits = new double[trials];
        double sum = 0;
        for (int trial = 0; trial < trials; trial++) {
            for (int t = 0; t < scales.length; t++)
                scales[t] = 1.0 + (rng.nextDouble() * 2 - 1) * noiseLevel;
            fits[trial] = CompositeFitnessMetric.computeDetailed(chromosome, taskRamMb,
                    taskStorageMb, taskBwMbps, taskLength, vmMips, numVms, scales,
                    vmRamCap, vmStorageCap, vmBwCap, cpu,
                    wCpu, wRam, wSto, wBw, wFair).composite;
            sum += fits[trial];
        }
        double mean = sum / trials, variance = 0;
        for (double f : fits) variance += (f - mean) * (f - mean);
        double std = Math.sqrt(variance / trials);
        return new RSIResult(Math.max(0, 1 - (mean == 0 ? 0 : std / mean)),
                mean, std, clean, trials, noiseLevel, fits);
    }
}
