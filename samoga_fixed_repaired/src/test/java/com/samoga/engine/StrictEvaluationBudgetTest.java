package com.samoga.engine;

import com.samoga.encoder.DecimalEncoder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StrictEvaluationBudgetTest {

    private static class CountingObjective extends MultiResourceObjective {
        long actualCalls = 0;

        CountingObjective() {
            super(20, 5);

            setTaskMips(doubles(20, 200));
            setTaskRamMb(doubles(20, 512));
            setTaskStorageMb(doubles(20, 1024));
            setTaskBwMbps(doubles(20, 50));
            setTaskLength(longs(20, 1000));

            setVmMips(doubles(5, 2000));
            setVmRamMb(doubles(5, 8192));
            setVmStorageMb(doubles(5, 100000));
            setVmBwMbps(doubles(5, 1000));
        }

        @Override
        public double evaluate(DecimalEncoder individual) {
            actualCalls++;
            return super.evaluate(individual);
        }
    }

    private static double[] doubles(int n, double value) {
        double[] a = new double[n];
        java.util.Arrays.fill(a, value);
        return a;
    }

    private static long[] longs(int n, long value) {
        long[] a = new long[n];
        java.util.Arrays.fill(a, value);
        return a;
    }

    private static SamogaEngine.Config config(long budget) {
        SamogaEngine.Config c = new SamogaEngine.Config();
        c.populationSize = 20;
        c.maxGenerations = 100;
        c.eliteRatio = 0.10;
        c.seed = 77L;
        c.verbose = false;
        c.convergenceWindow = 1000;
        c.starvationThreshold = 1000;
        c.maxEvaluations = budget;
        return c;
    }

    private static void assertExactBudget(long budget) {
        CountingObjective objective = new CountingObjective();
        SamogaEngine engine = new SamogaEngine(
                20, 5, objective, config(budget));

        DecimalEncoder result = engine.optimize();

        assertNotNull(result);
        assertEquals(budget, engine.getObjectiveEvaluationCount());
        assertEquals(budget, objective.actualCalls);
    }


    @Test
    void verifiesPartialGenerationAudit() {
        long[] budgets = {20, 21, 29, 38};
        int[] expectedGenerations = {0, 1, 1, 1};
        int[] expectedComparisons = {0, 1, 9, 18};

        for (int i = 0; i < budgets.length; i++) {
            CountingObjective objective = new CountingObjective();
            SamogaEngine engine = new SamogaEngine(
                    20, 5, objective, config(budgets[i]));

            engine.optimize();

            assertEquals(budgets[i], engine.getObjectiveEvaluationCount());
            assertEquals(budgets[i], objective.actualCalls);

            assertEquals(expectedGenerations[i],
                    engine.getShadeAuditHistory().size());

            int comparisons = engine.getShadeAuditHistory()
                    .stream()
                    .mapToInt(ShadeGenerationAudit::getComparisons)
                    .sum();

            assertEquals(expectedComparisons[i], comparisons,
                    "Incorrect offspring comparisons at budget " + budgets[i]);

            for (ShadeGenerationAudit audit : engine.getShadeAuditHistory()) {
                assertEquals(ShadeMemoryAudit.Status.PASS,
                        audit.getStatus(),
                        "SHADE audit failed at budget " + budgets[i]);
            }
        }
    }

    @Test
    void rejectsBudgetBelowPopulationSize() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new SamogaEngine(
                        20, 5, new CountingObjective(), config(19))
        );
    }

    @Test
    void stopsImmediatelyAfterInitialization() {
        assertExactBudget(20);
    }

    @Test
    void stopsAfterOneOffspringEvaluation() {
        assertExactBudget(21);
    }

    @Test
    void stopsPartwayThroughGeneration() {
        assertExactBudget(29);
    }

    @Test
    void stopsExactlyAt290Evaluations() {
        assertExactBudget(290);
    }

    @Test
    void fairnessCannotExceedBudget() {
        CountingObjective objective = new CountingObjective();
        SamogaEngine.Config c = config(40);
        c.starvationThreshold = 0;

        SamogaEngine engine =
                new SamogaEngine(20, 5, objective, c);

        engine.optimize();

        assertEquals(40, engine.getObjectiveEvaluationCount());
        assertEquals(40, objective.actualCalls);
    }

    @Test
    void zeroBudgetPreservesGenerationBasedBehavior() {
        CountingObjective objective = new CountingObjective();
        SamogaEngine.Config c = config(0);
        c.maxGenerations = 15;

        SamogaEngine engine =
                new SamogaEngine(20, 5, objective, c);

        engine.optimize();

        assertEquals(290, engine.getObjectiveEvaluationCount());
        assertEquals(290, objective.actualCalls);
        assertEquals(15, engine.getHistory().size());
    }
}
