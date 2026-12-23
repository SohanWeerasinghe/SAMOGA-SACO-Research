package com.samoga.engine;

/**
 * Fitness-adaptive genetic operator probabilities.
 *
 * Minimization objective: lower fitness is better.
 * Better individuals receive lower operator probabilities.
 */
public final class FitnessAdaptiveRates {

    private FitnessAdaptiveRates() {
    }

    public static double crossoverRate(
            double parentFitness1,
            double parentFitness2,
            double meanFitness,
            double bestFitness) {

        if (!Double.isFinite(parentFitness1)
                || !Double.isFinite(parentFitness2)) {
            throw new IllegalArgumentException(
                    "Both parent fitness values must be finite");
        }

        double betterParent = Math.min(parentFitness1, parentFitness2);

        return calculateRate(
                betterParent, meanFitness, bestFitness,
                0.50, 0.90);
    }

    public static double mutationRate(
            double parentFitness,
            double meanFitness,
            double bestFitness) {

        return mutationRate(parentFitness, meanFitness, bestFitness, 1.0);
    }

    /** As above, with the MR range [0.01, 0.10] multiplied by {@code factor}. */
    public static double mutationRate(
            double parentFitness,
            double meanFitness,
            double bestFitness,
            double factor) {

        return calculateRate(
                parentFitness, meanFitness, bestFitness,
                0.01 * factor, 0.10 * factor);
    }

    private static double calculateRate(
            double individualFitness,
            double meanFitness,
            double bestFitness,
            double minimumRate,
            double maximumRate) {

        if (!Double.isFinite(individualFitness)
                || !Double.isFinite(meanFitness)
                || !Double.isFinite(bestFitness)) {
            throw new IllegalArgumentException(
                    "Fitness values must be finite");
        }

        if (bestFitness > meanFitness) {
            throw new IllegalArgumentException(
                    "Best fitness cannot exceed mean fitness");
        }

        if (individualFitness >= meanFitness) {
            return maximumRate;
        }

        double denominator = meanFitness - bestFitness;

        if (denominator <= 0.0) {
            return maximumRate;
        }

        double normalized =
                (individualFitness - bestFitness) / denominator;

        normalized = Math.max(0.0, Math.min(1.0, normalized));

        return minimumRate
                + (maximumRate - minimumRate) * normalized;
    }
}
