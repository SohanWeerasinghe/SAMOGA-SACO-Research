package com.samoga.engine;

import com.samoga.metrics.GenerationStats;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FixedParameterGaTest {

    private MultiResourceObjective objective() {
        int n = 12;
        int m = 3;

        double[] taskMips = new double[n];
        double[] taskRam = new double[n];
        double[] taskStorage = new double[n];
        double[] taskBw = new double[n];
        long[] taskLength = new long[n];

        java.util.Arrays.fill(taskMips, 100);
        java.util.Arrays.fill(taskRam, 128);
        java.util.Arrays.fill(taskStorage, 256);
        java.util.Arrays.fill(taskBw, 10);
        java.util.Arrays.fill(taskLength, 1000);

        double[] vmMips = {1000, 1500, 2000};
        double[] vmRam = {4096, 4096, 4096};
        double[] vmStorage = {10000, 10000, 10000};
        double[] vmBw = {1000, 1000, 1000};

        return new MultiResourceObjective(n, m)
                .setTaskMips(taskMips)
                .setTaskRamMb(taskRam)
                .setTaskStorageMb(taskStorage)
                .setTaskBwMbps(taskBw)
                .setTaskLength(taskLength)
                .setVmMips(vmMips)
                .setVmRamMb(vmRam)
                .setVmStorageMb(vmStorage)
                .setVmBwMbps(vmBw)
                .setWeights(0.40, 0.20, 0.15, 0.15, 0.10);
    }

    private SamogaEngine.Config fixedConfig() {
        SamogaEngine.Config c = new SamogaEngine.Config();
        c.algorithmMode = SamogaEngine.AlgorithmMode.FIXED;
        c.fixedCr = 0.65;
        c.fixedMr = 0.08;
        c.populationSize = 20;
        c.maxGenerations = 10;
        c.maxEvaluations = 200;
        c.seed = 77L;
        c.verbose = false;
        return c;
    }

    @Test
    void fixedParametersRemainConstant() {
        SamogaEngine engine =
                new SamogaEngine(12, 3, objective(), fixedConfig());

        engine.optimize();

        assertFalse(engine.getHistory().isEmpty());

        for (GenerationStats s : engine.getHistory()) {
            assertEquals(0.65, s.cr, 1e-12);
            assertEquals(0.08, s.mr, 1e-12);
            assertTrue(Double.isNaN(s.meanArchiveCr));
            assertTrue(Double.isNaN(s.meanArchiveMr));
        }
    }

    @Test
    void fixedModeDoesNotUpdateShadeMemory() {
        SamogaEngine engine =
                new SamogaEngine(12, 3, objective(), fixedConfig());

        double[] beforeCr = engine.getShade().getCrHistory();
        double[] beforeMr = engine.getShade().getMrHistory();

        engine.optimize();

        assertArrayEquals(beforeCr, engine.getShade().getCrHistory());
        assertArrayEquals(beforeMr, engine.getShade().getMrHistory());
        assertEquals(0, engine.getShade().getCommitCount());
        assertTrue(engine.getShadeAuditHistory().isEmpty());
    }

    @Test
    void fixedModeRespectsEvaluationBudget() {
        SamogaEngine.Config c = fixedConfig();
        c.maxEvaluations = 29;

        SamogaEngine engine =
                new SamogaEngine(12, 3, objective(), c);

        engine.optimize();

        assertEquals(29L, engine.getObjectiveEvaluationCount());
        assertEquals(1, engine.getHistory().size());
    }

    @Test
    void fixedModeIsReproducibleWithSameSeed() {
        SamogaEngine first =
                new SamogaEngine(12, 3, objective(), fixedConfig());

        SamogaEngine second =
                new SamogaEngine(12, 3, objective(), fixedConfig());

        first.optimize();
        second.optimize();

        assertEquals(first.getObjectiveEvaluationCount(),
                second.getObjectiveEvaluationCount());
        assertEquals(first.getBestFitness(),
                second.getBestFitness(), 1e-12);
        assertEquals(first.getHistory().size(),
                second.getHistory().size());

        for (int i = 0; i < first.getHistory().size(); i++) {
            assertEquals(first.getHistory().get(i).bestFitness,
                    second.getHistory().get(i).bestFitness, 1e-12);
        }
    }

    @Test
    void defaultAlgorithmModeRemainsShade() {
        SamogaEngine.Config c = new SamogaEngine.Config();
        assertEquals(SamogaEngine.AlgorithmMode.SHADE, c.algorithmMode);
    }

    @Test
    void invalidFixedParametersAreRejected() {
        SamogaEngine.Config c = fixedConfig();
        c.fixedCr = Double.NaN;

        SamogaEngine.Config invalidCr = c;
        assertThrows(IllegalArgumentException.class,
                () -> new SamogaEngine(12, 3, objective(), invalidCr));

        c = fixedConfig();
        c.fixedMr = 1.5;
        SamogaEngine.Config invalid = c;

        assertThrows(IllegalArgumentException.class,
                () -> new SamogaEngine(12, 3, objective(), invalid));
    }
}
