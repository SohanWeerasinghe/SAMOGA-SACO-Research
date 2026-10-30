package com.samoga.engine;

import com.samoga.encoder.DecimalEncoder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class EvaluationBudgetTest {

    private static final class CountingObjective
            extends MultiResourceObjective {

        private long actualCalls = 0;

        CountingObjective(int tasks, int vms) {
            super(tasks, vms);

            setTaskMips(fill(tasks, 200));
            setTaskRamMb(fill(tasks, 512));
            setTaskStorageMb(fill(tasks, 1024));
            setTaskBwMbps(fill(tasks, 50));
            setTaskLength(lengths(tasks, 1000));

            setVmMips(fill(vms, 2000));
            setVmRamMb(fill(vms, 8192));
            setVmStorageMb(fill(vms, 100000));
            setVmBwMbps(fill(vms, 1000));
        }

        @Override
        public double evaluate(DecimalEncoder individual) {
            actualCalls++;
            return super.evaluate(individual);
        }

        long getActualCalls() {
            return actualCalls;
        }
    }

    private static double[] fill(int n, double value) {
        double[] result = new double[n];
        java.util.Arrays.fill(result, value);
        return result;
    }

    private static long[] lengths(int n, long value) {
        long[] result = new long[n];
        java.util.Arrays.fill(result, value);
        return result;
    }

    private static SamogaEngine.Config config(int generations) {
        SamogaEngine.Config c = new SamogaEngine.Config();
        c.populationSize = 20;
        c.maxGenerations = generations;
        c.eliteRatio = 0.10;
        c.seed = 77L;
        c.verbose = false;
        c.starvationThreshold = 1000;
        c.convergenceWindow = 1000;
        return c;
    }

    @Test
    void initializationUsesExactlyOneEvaluationPerIndividual() {
        CountingObjective objective = new CountingObjective(20, 5);
        SamogaEngine engine = new SamogaEngine(
                20, 5, objective, config(0));

        engine.optimize();

        assertEquals(20L, engine.getObjectiveEvaluationCount());
        assertEquals(20L, objective.getActualCalls());
    }

    @Test
    void fifteenGenerationsUseExactly290Evaluations() {
        CountingObjective objective = new CountingObjective(20, 5);
        SamogaEngine engine = new SamogaEngine(
                20, 5, objective, config(15));

        engine.optimize();

        long expected = 20L + 15L * (20L - 2L);

        assertEquals(290L, expected);
        assertEquals(expected, engine.getObjectiveEvaluationCount());
        assertEquals(expected, objective.getActualCalls());
        assertEquals(15, engine.getHistory().size());
    }

    @Test
    void counterMatchesActualCallsWithFairnessAgingEnabled() {
        CountingObjective objective = new CountingObjective(20, 5);
        SamogaEngine.Config c = config(15);
        c.starvationThreshold = 0;

        SamogaEngine engine = new SamogaEngine(
                20, 5, objective, c);

        engine.optimize();

        long expectedWithoutRescues =
                20L + engine.getHistory().size() * 18L;

        assertEquals(
                objective.getActualCalls(),
                engine.getObjectiveEvaluationCount(),
                "Engine counter must match independently observed calls"
        );

        assertTrue(
                engine.getObjectiveEvaluationCount()
                        >= expectedWithoutRescues,
                "Fairness aging must not produce uncounted evaluations"
        );
    }
}
