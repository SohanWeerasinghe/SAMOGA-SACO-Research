package com.samoga.engine;

import com.samoga.encoder.DecimalEncoder;
import com.samoga.metrics.GenerationStats;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FitnessAdaptiveGaIntegrationTest {

    private static class CountingObjective extends MultiResourceObjective {
        long actualCalls = 0;

        CountingObjective() {
            super(12, 3);

            setTaskMips(fill(12, 100));
            setTaskRamMb(fill(12, 128));
            setTaskStorageMb(fill(12, 256));
            setTaskBwMbps(fill(12, 10));
            setTaskLength(lengths(12, 1000));

            setVmMips(new double[]{1000, 1500, 2000});
            setVmRamMb(fill(3, 4096));
            setVmStorageMb(fill(3, 10000));
            setVmBwMbps(fill(3, 1000));
        }

        @Override
        public double evaluate(DecimalEncoder individual) {
            actualCalls++;
            return super.evaluate(individual);
        }
    }

    private static double[] fill(int n, double value) {
        double[] values = new double[n];
        java.util.Arrays.fill(values, value);
        return values;
    }

    private static long[] lengths(int n, long value) {
        long[] values = new long[n];
        java.util.Arrays.fill(values, value);
        return values;
    }

    private static SamogaEngine.Config config(long budget) {
        SamogaEngine.Config c = new SamogaEngine.Config();
        c.algorithmMode = SamogaEngine.AlgorithmMode.FITNESS_ADAPTIVE;
        c.populationSize = 20;
        c.maxGenerations = 20;
        c.maxEvaluations = budget;
        c.convergenceWindow = 1000;
        c.starvationThreshold = 1000;
        c.seed = 77L;
        c.verbose = false;
        return c;
    }

    @Test
    void adaptiveRatesAreValidAndRecorded() {
        SamogaEngine engine =
                new SamogaEngine(12, 3, new CountingObjective(), config(200));

        engine.optimize();

        assertFalse(engine.getHistory().isEmpty());

        for (GenerationStats stats : engine.getHistory()) {
            assertTrue(Double.isFinite(stats.cr));
            assertTrue(Double.isFinite(stats.mr));

            assertTrue(stats.cr >= 0.50 && stats.cr <= 0.90);
            assertTrue(stats.mr >= 0.01 && stats.mr <= 0.10);

            assertTrue(Double.isNaN(stats.meanArchiveCr));
            assertTrue(Double.isNaN(stats.meanArchiveMr));
        }
    }

    @Test
    void adaptiveModeDoesNotModifyShadeMemory() {
        SamogaEngine engine =
                new SamogaEngine(12, 3, new CountingObjective(), config(200));

        double[] beforeCr = engine.getShade().getCrHistory();
        double[] beforeMr = engine.getShade().getMrHistory();

        engine.optimize();

        assertArrayEquals(beforeCr, engine.getShade().getCrHistory());
        assertArrayEquals(beforeMr, engine.getShade().getMrHistory());
        assertEquals(0, engine.getShade().getCommitCount());
        assertTrue(engine.getShadeAuditHistory().isEmpty());
    }

    @Test
    void adaptiveModeRespectsPartialEvaluationBudget() {
        for (long budget : new long[]{20, 21, 29, 38, 200}) {
            CountingObjective objective = new CountingObjective();

            SamogaEngine engine =
                    new SamogaEngine(12, 3, objective, config(budget));

            assertNotNull(engine.optimize());

            assertEquals(budget, engine.getObjectiveEvaluationCount());
            assertEquals(budget, objective.actualCalls);
        }
    }

    @Test
    void adaptiveModeIsReproducibleWithSameSeed() {
        SamogaEngine first =
                new SamogaEngine(12, 3, new CountingObjective(), config(200));

        SamogaEngine second =
                new SamogaEngine(12, 3, new CountingObjective(), config(200));

        first.optimize();
        second.optimize();

        assertEquals(first.getObjectiveEvaluationCount(),
                second.getObjectiveEvaluationCount());

        assertEquals(first.getBestFitness(),
                second.getBestFitness(), 1e-12);

        assertEquals(first.getHistory().size(),
                second.getHistory().size());

        for (int i = 0; i < first.getHistory().size(); i++) {
            GenerationStats a = first.getHistory().get(i);
            GenerationStats b = second.getHistory().get(i);

            assertEquals(a.bestFitness, b.bestFitness, 1e-12);
            assertEquals(a.cr, b.cr, 1e-12);
            assertEquals(a.mr, b.mr, 1e-12);
        }
    }
}
