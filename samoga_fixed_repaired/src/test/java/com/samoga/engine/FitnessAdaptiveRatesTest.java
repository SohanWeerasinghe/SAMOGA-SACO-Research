package com.samoga.engine;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FitnessAdaptiveRatesTest {

    private static final double EPS = 1e-12;

    @Test
    void bestIndividualReceivesMinimumRates() {
        assertEquals(0.50,
                FitnessAdaptiveRates.crossoverRate(10, 15, 20, 10),
                EPS);

        assertEquals(0.01,
                FitnessAdaptiveRates.mutationRate(10, 20, 10),
                EPS);
    }

    @Test
    void averageIndividualReceivesMaximumRates() {
        assertEquals(0.90,
                FitnessAdaptiveRates.crossoverRate(20, 25, 20, 10),
                EPS);

        assertEquals(0.10,
                FitnessAdaptiveRates.mutationRate(20, 20, 10),
                EPS);
    }

    @Test
    void intermediateFitnessProducesInterpolatedRates() {
        assertEquals(0.70,
                FitnessAdaptiveRates.crossoverRate(15, 18, 20, 10),
                EPS);

        assertEquals(0.055,
                FitnessAdaptiveRates.mutationRate(15, 20, 10),
                EPS);
    }

    @Test
    void weakerIndividualsReceiveMaximumRates() {
        assertEquals(0.90,
                FitnessAdaptiveRates.crossoverRate(25, 30, 20, 10),
                EPS);

        assertEquals(0.10,
                FitnessAdaptiveRates.mutationRate(25, 20, 10),
                EPS);
    }

    @Test
    void equalFitnessPopulationUsesMaximumRates() {
        assertEquals(0.90,
                FitnessAdaptiveRates.crossoverRate(10, 10, 10, 10),
                EPS);

        assertEquals(0.10,
                FitnessAdaptiveRates.mutationRate(10, 10, 10),
                EPS);
    }

    @Test
    void invalidFitnessValuesAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> FitnessAdaptiveRates.mutationRate(
                        Double.NaN, 20, 10));

        assertThrows(IllegalArgumentException.class,
                () -> FitnessAdaptiveRates.crossoverRate(
                        10, Double.POSITIVE_INFINITY, 20, 10));

        assertThrows(IllegalArgumentException.class,
                () -> FitnessAdaptiveRates.mutationRate(10, 5, 10));
    }
}
