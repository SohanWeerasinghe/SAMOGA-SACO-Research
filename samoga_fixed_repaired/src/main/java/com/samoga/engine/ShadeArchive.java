package com.samoga.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * SHADE History Archive for self-adaptive parameter control.
 *
 * <p>Implements the Success-History based Adaptive Differential Evolution (SHADE)
 * memory mechanism, adapted here for the SAMOGA genetic algorithm. Instead of
 * tuning DE mutation/scale factors, it tunes GA crossover rate (CR) and mutation
 * rate (MR) based on which parameter values led to fitness improvements in
 * previous generations.
 *
 * <p>Algorithm reference:
 * R. Tanabe and A. Fukunaga, "Success-history based parameter adaptation for
 * Differential Evolution," IEEE CEC 2013.
 *
 * <p>Adaptation for GA:
 * <ul>
 *   <li>CR archive tracks crossover rates that produced better offspring</li>
 *   <li>MR archive tracks mutation rates that produced better offspring</li>
 *   <li>Each generation samples CR and MR from the archive using Cauchy/Gaussian
 *       distributions centered on historically successful values</li>
 *   <li>Archive is updated at end of each generation with a Lehmer mean of
 *       successful parameter values, weighted by fitness improvement</li>
 * </ul>
 */
public class ShadeArchive {

    private final int archiveSize;          // H in the SHADE paper
    private final double[] crHistory;       // successful crossover rates
    private final double[] mrHistory;       // successful mutation rates
    private int commitCount = 0;
    private int pointer;                    // current write position (circular)
    private final Random rng;

    /** Spread of the Cauchy draw for MR. */
    private double mrSpread = 0.1;

    // Tracking successful parameters within a generation
    private final List<Double> successCr = new ArrayList<>();
    private final List<Double> successMr = new ArrayList<>();
    private final List<Double> deltaFitness = new ArrayList<>();  // Δf weights

    // Current generation's sampled values
    private double currentCr;
    private double currentMr;

    // Sensible defaults and bounds
    private static final double CR_MIN  = 0.05;
    private static final double CR_MAX  = 0.95;
    private static final double MR_MIN  = 0.001;
    private static final double MR_MAX  = 0.30;

    /**
     * @param archiveSize size H of the history archive (typically 5–100)
     */
    public ShadeArchive(int archiveSize) {
        this(archiveSize, new Random());
    }

    public ShadeArchive(int archiveSize, Random rng) {
        if (archiveSize <= 0) throw new IllegalArgumentException("Archive size must be positive");
        this.archiveSize = archiveSize;
        this.crHistory   = new double[archiveSize];
        this.mrHistory   = new double[archiveSize];
        this.pointer     = 0;
        this.rng         = java.util.Objects.requireNonNull(rng);

        // Initialize archive with default midpoint values
        java.util.Arrays.fill(crHistory, 0.5);
        java.util.Arrays.fill(mrHistory, 0.05);
    }

    /** Change the spread of the MR draw (default 0.1). */
    public void setMrSpread(double spread) {
        if (!Double.isFinite(spread) || spread <= 0)
            throw new IllegalArgumentException("MR spread must be positive");
        this.mrSpread = spread;
    }

    // -------------------------------------------------------------------------
    // Parameter Sampling
    // -------------------------------------------------------------------------

    /**
     * Sample crossover rate CR for the current generation.
     * Drawn from Gaussian N(μCR, 0.1) where μCR is a random archive entry.
     *
     * @return clamped crossover rate in [CR_MIN, CR_MAX]
     */
    public double sampleCrossoverRate() {
        double mu = crHistory[rng.nextInt(archiveSize)];
        double cr = mu + 0.1 * rng.nextGaussian();
        currentCr = clamp(cr, CR_MIN, CR_MAX);
        return currentCr;
    }

    /**
     * Sample mutation rate MR for the current generation.
     * Drawn from Cauchy C(μMR, spread), spread 0.1 by default - heavy tails allow occasional large jumps.
     *
     * @return clamped mutation rate in [MR_MIN, MR_MAX]
     */
    public double sampleMutationRate() {
        double mu  = mrHistory[rng.nextInt(archiveSize)];
        double mr  = mu + mrSpread * cauchySample();
        currentMr  = clamp(mr, MR_MIN, MR_MAX);
        return currentMr;
    }

    // -------------------------------------------------------------------------
    // Archive Update
    // -------------------------------------------------------------------------

    /**
     * Record a successful CR/MR pair and the fitness improvement it produced.
     * Call this whenever an offspring beats its parent.
     *
     * @param cr    the crossover rate used
     * @param mr    the mutation rate used
     * @param delta fitness improvement (parent_fitness - offspring_fitness, must be > 0)
     */
    public void recordSuccess(double cr, double mr, double delta) {
        if (delta <= 0) return;
        successCr.add(cr);
        successMr.add(mr);
        deltaFitness.add(delta);
    }

    /**
     * Commit all successful parameters from this generation into the archive.
     * Uses weighted Lehmer mean (power=2), weighted by Δfitness.
     * Call once per generation after evaluating all offspring.
     */
    public void commitGeneration() {
        if (successCr.isEmpty()) return;   // no improvements this generation

        double meanCr = weightedLehmerMean(successCr, deltaFitness);
        double meanMr = weightedLehmerMean(successMr, deltaFitness);

        crHistory[pointer] = clamp(meanCr, CR_MIN, CR_MAX);
        mrHistory[pointer] = clamp(meanMr, MR_MIN, MR_MAX);
        pointer = (pointer + 1) % archiveSize;
        commitCount++;

        successCr.clear();
        successMr.clear();
        deltaFitness.clear();
    }

    // -------------------------------------------------------------------------
    // Diagnostics
    // -------------------------------------------------------------------------

    /** @return mean of all CR values currently in the archive */
    public double getMeanCr() {
        double sum = 0;
        for (double v : crHistory) sum += v;
        return sum / archiveSize;
    }

    /** @return mean of all MR values currently in the archive */
    public double getMeanMr() {
        double sum = 0;
        for (double v : mrHistory) sum += v;
        return sum / archiveSize;
    }

    /** @return snapshot of CR history for logging/visualization */
    public double[] getCrHistory() {
        return java.util.Arrays.copyOf(crHistory, archiveSize);
    }

    /** @return snapshot of MR history for logging/visualization */
    public double[] getMrHistory() {
        return java.util.Arrays.copyOf(mrHistory, archiveSize);
    }

    /** @return number of successful parameter records committed so far */
    public int getCommitCount() {
        return commitCount;
    }

    // -------------------------------------------------------------------------
    // Internal helpers
    // -------------------------------------------------------------------------

    /**
     * Weighted Lehmer mean of order 2: Σ(w_i × v_i²) / Σ(w_i × v_i).
     * Naturally up-weights larger values, appropriate for GA parameter tuning.
     */
    private double weightedLehmerMean(List<Double> values, List<Double> weights) {
        double num = 0, den = 0;
        for (int i = 0; i < values.size(); i++) {
            double v = values.get(i);
            double w = weights.get(i);
            num += w * v * v;
            den += w * v;
        }
        return (den == 0) ? 0.5 : num / den;
    }

    /** Standard Cauchy sample via inverse CDF. */
    private double cauchySample() {
        return Math.tan(Math.PI * (rng.nextDouble() - 0.5));
    }

    private double clamp(double v, double min, double max) {
        return Math.max(min, Math.min(max, v));
    }
}
