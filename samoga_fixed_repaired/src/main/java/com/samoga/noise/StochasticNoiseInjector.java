package com.samoga.noise;

import com.samoga.encoder.DecimalEncoder;
import com.samoga.engine.MultiResourceObjective;

import java.util.Random;

/** Legacy demand perturbation utilities and canonical fixed-schedule sensitivity.
 * perturbUniform/Gaussian/Spike return demand samples for external callers.
 * computeRollingStabilityIndex uses uniform task-duration noise, the same model
 * as RollingStabilityIndex, without mutating the supplied objective.
 */
public class StochasticNoiseInjector {

    private final double noiseLevel;   // fraction of MIPS to perturb, e.g. 0.10 = ±10%
    private final Random rng;

    // We perturb a copy of the MIPS array — never the original
    private final double[] originalMips;
    private final double[] perturbedMips;
    private final int numTasks;

    /**
     * @param originalMips the baseline task MIPS requirements from the workload parser
     * @param noiseLevel   perturbation magnitude as a fraction (0.10 = ±10%)
     */
    public StochasticNoiseInjector(double[] originalMips, double noiseLevel) {
        if (!Double.isFinite(noiseLevel) || noiseLevel < 0 || noiseLevel >= 1)
            throw new IllegalArgumentException("Noise must be in [0,1)");
        this.numTasks      = originalMips.length;
        this.originalMips  = originalMips.clone();
        this.perturbedMips = new double[numTasks];
        this.noiseLevel    = noiseLevel;
        this.rng           = new Random();
    }

    // -------------------------------------------------------------------------
    // Perturbation
    // -------------------------------------------------------------------------

    /**
     * Inject uniform noise into task MIPS requirements.
     * Each task's MIPS is independently scaled by U(1 - noise, 1 + noise).
     *
     * @return array of perturbed MIPS values (safe to pass to objective function)
     */
    public double[] perturbUniform() {
        for (int t = 0; t < numTasks; t++) {
            double scale = 1.0 + (rng.nextDouble() * 2 - 1.0) * noiseLevel;
            perturbedMips[t] = Math.max(1.0, originalMips[t] * scale);
        }
        return perturbedMips.clone();
    }

    /**
     * Inject Gaussian noise (σ = noiseLevel × MIPS).
     * More realistic for CPU frequency variations.
     *
     * @return array of perturbed MIPS values
     */
    public double[] perturbGaussian() {
        for (int t = 0; t < numTasks; t++) {
            double noise = rng.nextGaussian() * noiseLevel * originalMips[t];
            perturbedMips[t] = Math.max(1.0, originalMips[t] + noise);
        }
        return perturbedMips.clone();
    }

    /**
     * Inject spike noise: most tasks undisturbed, a fraction get large perturbations.
     * Models bursty interference (e.g., noisy neighbour in a public cloud).
     *
     * @param spikeFraction fraction of tasks to spike (e.g. 0.05 = 5%)
     * @param spikeAmplitude MIPS multiplier for spiked tasks (e.g. 2.0 = double load)
     * @return array of perturbed MIPS values
     */
    public double[] perturbSpike(double spikeFraction, double spikeAmplitude) {
        System.arraycopy(originalMips, 0, perturbedMips, 0, numTasks);
        for (int t = 0; t < numTasks; t++) {
            if (rng.nextDouble() < spikeFraction) {
                perturbedMips[t] = originalMips[t] * spikeAmplitude;
            }
        }
        return perturbedMips.clone();
    }

    // -------------------------------------------------------------------------
    // Rolling Stability Index
    // -------------------------------------------------------------------------

    /**
     * Compute the Rolling Stability Index (RSI) of a schedule under noise.
     *
     * <p>Runs {@code trials} perturbed evaluations, records fitness for each,
     * then computes RSI = 1 - CV(fitness) where CV = σ/μ.
     *
     * @param schedule  the fixed schedule to stress-test
     * @param objective the objective function (kept unchanged)
     * @param trials    number of noise trials (recommend ≥ 30 for statistical validity)
     * @return RSI in [0, 1]; higher is better
     */
    public RsiResult computeRollingStabilityIndex(DecimalEncoder schedule,
                                                   MultiResourceObjective objective,
                                                   int trials) {
        var result = objective.stability(schedule, noiseLevel, trials, 2024L);
        return new RsiResult(result.rsi, result.meanFitnessNoisy,
                result.stdDevFitnessNoisy, result.trialFitnesses);
    }

    /**
     * Compute RSI using the default trial count (30).
     */
    public RsiResult computeRollingStabilityIndex(DecimalEncoder schedule,
                                                   MultiResourceObjective objective) {
        return computeRollingStabilityIndex(schedule, objective, 30);
    }

    // -------------------------------------------------------------------------
    // Result record
    // -------------------------------------------------------------------------

    public static class RsiResult {
        public final double   rsi;
        public final double   meanFitness;
        public final double   stdDevFitness;
        public final double[] trialFitness;

        public RsiResult(double rsi, double mean, double std, double[] trials) {
            this.rsi           = rsi;
            this.meanFitness   = mean;
            this.stdDevFitness = std;
            this.trialFitness  = trials;
        }

        /** @return true if this schedule is considered robust (RSI ≥ 0.90) */
        public boolean isRobust() {
            return rsi >= 0.90;
        }

        @Override public String toString() {
            return String.format("RSI=%.4f  μ=%.6f  σ=%.6f  [%s]",
                    rsi, meanFitness, stdDevFitness, isRobust() ? "ROBUST" : "UNSTABLE");
        }
    }

    // -------------------------------------------------------------------------
    // Accessors
    // -------------------------------------------------------------------------

    public double   getNoiseLevel()   { return noiseLevel;     }
    public double[] getOriginalMips() { return originalMips.clone(); }
}
