package com.samoga.engine;

import com.samoga.encoder.DecimalEncoder;
import com.samoga.metrics.GenerationStats;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The fairness-aging step must never make the reported best solution worse.
 * Here one VM is ten times faster than the rest, so a good schedule puts most
 * tasks on it (overloaded by task count). Moving tasks off it hurts makespan,
 * which used to overwrite the best fitness with a worse value.
 */
class FairnessAgingTest {

    private static final int TASKS = 20;
    private static final int VMS = 4;

    private static MultiResourceObjective objective() {
        double[] d = new double[TASKS];
        Arrays.fill(d, 100);
        long[] len = new long[TASKS];
        Arrays.fill(len, 1000);
        return new MultiResourceObjective(TASKS, VMS)
                .setTaskMips(d).setTaskRamMb(d).setTaskStorageMb(d)
                .setTaskBwMbps(d).setTaskLength(len)
                .setVmMips(new double[]{10_000, 1_000, 1_000, 1_000})
                .setWeights(0.9, 0.025, 0.025, 0.025, 0.025);
    }

    private static SamogaEngine.Config config(SamogaEngine.AlgorithmMode mode, double eliteRatio) {
        SamogaEngine.Config c = new SamogaEngine.Config();
        c.eliteRatio = eliteRatio;
        c.algorithmMode = mode;
        c.populationSize = 20;
        c.maxGenerations = 600;
        c.maxEvaluations = 8000;
        c.convergenceWindow = 10_000;
        c.starvationThreshold = 2;
        c.seed = 3L;
        c.verbose = false;
        return c;
    }

    @Test
    void bestFitnessNeverGetsWorseAndMatchesTheBestSchedule() {
        // eliteRatio 0 is the case where the old in-place overwrite showed up in
        // the reported best (with elitism, updateBest() usually restored it).
        for (double elite : new double[]{0.0, 0.10})
        for (SamogaEngine.AlgorithmMode mode : SamogaEngine.AlgorithmMode.values()) {
            MultiResourceObjective obj = objective();
            SamogaEngine engine = new SamogaEngine(TASKS, VMS, obj, config(mode, elite));
            DecimalEncoder best = engine.optimize();

            List<GenerationStats> h = engine.getHistory();
            for (int i = 1; i < h.size(); i++) {
                assertTrue(h.get(i).bestFitness <= h.get(i - 1).bestFitness + 1e-15,
                        mode + ": best fitness got worse at generation " + i);
            }
            assertEquals(obj.evaluate(best), engine.getBestFitness(), 1e-12, mode.name());
            assertTrue(engine.getFairnessRescueAttempts() > 0,
                    mode + ": scenario should trigger the fairness step");
            assertTrue(engine.getFairnessRescuesAccepted() < engine.getFairnessRescueAttempts(),
                    mode + ": some harmful rescues should have been rejected");
            assertEquals(8000, engine.getObjectiveEvaluationCount(), mode.name());
        }
    }
}
