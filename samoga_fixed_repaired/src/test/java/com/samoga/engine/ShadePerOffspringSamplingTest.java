package com.samoga.engine;

import com.samoga.encoder.DecimalEncoder;
import com.samoga.metrics.GenerationStats;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * SHADE must sample CR and MR per offspring (not once per generation) and
 * credit each success to the values that produced it.
 */
class ShadePerOffspringSamplingTest {

    private static final int TASKS = 60;
    private static final int VMS = 6;

    private static MultiResourceObjective objective() {
        Random r = new Random(5);
        double[] ram = new double[TASKS], sto = new double[TASKS],
                bw = new double[TASKS], mips = new double[TASKS];
        long[] len = new long[TASKS];
        for (int t = 0; t < TASKS; t++) {
            ram[t] = 100 + r.nextDouble() * 4000;
            sto[t] = 500 + r.nextDouble() * 9000;
            bw[t] = 10 + r.nextDouble() * 500;
            mips[t] = 500;
            len[t] = 100 + r.nextInt(5000);
        }
        double[] vmMips = {1000, 1000, 2000, 2000, 4000, 1000};
        return new MultiResourceObjective(TASKS, VMS)
                .setTaskMips(mips).setTaskRamMb(ram).setTaskStorageMb(sto)
                .setTaskBwMbps(bw).setTaskLength(len).setVmMips(vmMips);
    }

    private static SamogaEngine.Config config(SamogaEngine.AlgorithmMode mode, long seed) {
        SamogaEngine.Config c = new SamogaEngine.Config();
        c.algorithmMode = mode;
        c.populationSize = 30;
        c.maxGenerations = 200;
        c.maxEvaluations = 3000;
        c.convergenceWindow = 10_000;
        c.seed = seed;
        c.verbose = false;
        return c;
    }

    @Test
    void successesWithinOneGenerationCarryDifferentCrValues() {
        SamogaEngine engine = new SamogaEngine(TASKS, VMS, objective(),
                config(SamogaEngine.AlgorithmMode.SHADE, 11L));
        engine.optimize();

        boolean sawDistinct = false;
        for (ShadeGenerationAudit audit : engine.getShadeAuditHistory()) {
            List<Double> cr = audit.getSuccessfulCr();
            if (cr.size() >= 2 && new HashSet<>(cr).size() >= 2) {
                sawDistinct = true;
                break;
            }
        }
        assertTrue(sawDistinct,
                "Per-offspring sampling must give different CR values "
                        + "to successes within the same generation");
    }

    @Test
    void everyMemoryUpdateMatchesTheRecordedPerOffspringSuccesses() {
        SamogaEngine engine = new SamogaEngine(TASKS, VMS, objective(),
                config(SamogaEngine.AlgorithmMode.SHADE, 12L));
        engine.optimize();

        assertFalse(engine.getShadeAuditHistory().isEmpty());
        for (ShadeGenerationAudit audit : engine.getShadeAuditHistory()) {
            assertEquals(ShadeMemoryAudit.Status.PASS, audit.getStatus());
        }
        assertTrue(engine.getShade().getCommitCount() > 0,
                "Memory should have been updated at least once");
    }

    @Test
    void memoryLearnsAwayFromItsInitialValues() {
        SamogaEngine engine = new SamogaEngine(TASKS, VMS, objective(),
                config(SamogaEngine.AlgorithmMode.SHADE, 13L));
        engine.optimize();

        Set<Double> crSlots = new HashSet<>();
        for (double v : engine.getShade().getCrHistory()) crSlots.add(v);
        assertTrue(crSlots.size() > 1,
                "Memory slots should hold different learned CR values");
    }

    @Test
    void reportedRatesAreGenerationMeansOfSamples() {
        SamogaEngine engine = new SamogaEngine(TASKS, VMS, objective(),
                config(SamogaEngine.AlgorithmMode.SHADE, 14L));
        engine.optimize();

        List<GenerationStats> history = engine.getHistory();
        List<ShadeGenerationAudit> audits = engine.getShadeAuditHistory();
        assertEquals(history.size(), audits.size());
        for (int i = 0; i < history.size(); i++) {
            if (audits.get(i).getComparisons() == 0) continue;
            assertEquals(audits.get(i).getMeanSampledCr(), history.get(i).cr, 1e-12);
            assertEquals(audits.get(i).getMeanSampledMr(), history.get(i).mr, 1e-12);
        }
    }

    @Test
    void sameSeedReproducesTheRunExactlyInEveryMode() {
        for (SamogaEngine.AlgorithmMode mode : SamogaEngine.AlgorithmMode.values()) {
            SamogaEngine a = new SamogaEngine(TASKS, VMS, objective(), config(mode, 21L));
            SamogaEngine b = new SamogaEngine(TASKS, VMS, objective(), config(mode, 21L));
            DecimalEncoder ra = a.optimize();
            DecimalEncoder rb = b.optimize();
            assertArrayEquals(ra.getChromosome(), rb.getChromosome(), mode.name());
            assertEquals(a.getBestFitness(), b.getBestFitness(), 0.0, mode.name());
        }
    }

    @Test
    void allModesUseExactlyTheSameEvaluationBudget() {
        for (SamogaEngine.AlgorithmMode mode : SamogaEngine.AlgorithmMode.values()) {
            SamogaEngine engine = new SamogaEngine(TASKS, VMS, objective(), config(mode, 31L));
            engine.optimize();
            assertEquals(3000, engine.getObjectiveEvaluationCount(), mode.name());
        }
    }

    @Test
    void reportedBestFitnessMatchesReportedBestSchedule() {
        for (SamogaEngine.AlgorithmMode mode : SamogaEngine.AlgorithmMode.values()) {
            MultiResourceObjective obj = objective();
            SamogaEngine engine = new SamogaEngine(TASKS, VMS, obj, config(mode, 41L));
            DecimalEncoder best = engine.optimize();
            assertEquals(obj.evaluate(best), engine.getBestFitness(), 1e-12, mode.name());
        }
    }
}
