package com.samoga.engine;

import com.samoga.encoder.DecimalEncoder;
import com.samoga.metrics.evaluators.CompositeFitnessMetric;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class CapacityModelTest {

    @Test
    void eachOfTheFourResourcesCanExcludeAVm() {
        CapacityModel.Fleet fleet = CapacityModel.heterogeneousFleet(10);
        int small = -1, large = -1;
        for (int v = 0; v < fleet.size(); v++) {
            if (fleet.cores[v] == 1) small = v;
            if (fleet.cores[v] == 4) large = v;
        }
        assertTrue(small >= 0 && large >= 0, "fleet should contain both extremes");

        // task: cores, ram, storage, bw. Each row exceeds the small VM in exactly one resource.
        double[][] tasks = {
                {2, 100, 100, 10},        // CPU
                {0.5, 3000, 100, 10},     // RAM
                {0.5, 100, 30000, 10},    // storage
                {0.5, 100, 100, 800},     // bandwidth
                {0.5, 100, 100, 10},      // fits everywhere
        };
        boolean[][] allowed = CapacityModel.eligibility(
                col(tasks, 0), col(tasks, 1), col(tasks, 2), col(tasks, 3), fleet);
        for (int t = 0; t < 4; t++) {
            assertFalse(allowed[t][small], "task " + t + " must not fit the small VM");
            assertTrue(allowed[t][large], "task " + t + " must fit the large VM");
        }
        for (int v = 0; v < fleet.size(); v++) assertTrue(allowed[4][v]);
    }

    @Test
    void taskThatFitsNowhereIsReportedAsInfeasible() {
        CapacityModel.Fleet fleet = CapacityModel.heterogeneousFleet(10);
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> CapacityModel.eligibility(new double[]{8}, new double[]{1},
                        new double[]{1}, new double[]{1}, fleet));
        assertTrue(e.getMessage().startsWith("INFEASIBLE"));
    }

    @Test
    void legacyFleetKeepsEarlierVmSpecifications() {
        CapacityModel.Fleet legacy = CapacityModel.legacyFleet(10);
        CapacityModel.Fleet het = CapacityModel.heterogeneousFleet(10);
        assertArrayEquals(het.mips, legacy.mips, 0.0);
        for (int v = 0; v < 10; v++) {
            assertEquals(32_768, legacy.ramMb[v]);
            assertEquals(1_000_000, legacy.storageMb[v]);
            assertEquals(10_000, legacy.bwMbps[v]);
        }
    }

    @Test
    void engineNeverReturnsAScheduleThatBreaksCapacity() {
        int tasks = 80;
        CapacityModel.Fleet fleet = CapacityModel.heterogeneousFleet(10);
        Random r = new Random(8);
        double[] cores = new double[tasks], ram = new double[tasks],
                sto = new double[tasks], bw = new double[tasks];
        long[] len = new long[tasks];
        for (int t = 0; t < tasks; t++) {
            cores[t] = r.nextInt(4) + 0.5;           // 0.5 .. 3.5 cores
            ram[t] = 100 + r.nextDouble() * 7000;
            sto[t] = 100 + r.nextDouble() * 90_000;
            bw[t] = 10 + r.nextDouble() * 1_800;
            len[t] = 1000 + r.nextInt(20_000);
        }
        boolean[][] allowed = CapacityModel.eligibility(cores, ram, sto, bw, fleet);

        for (SamogaEngine.AlgorithmMode mode : SamogaEngine.AlgorithmMode.values()) {
            MultiResourceObjective obj = new MultiResourceObjective(tasks, 10)
                    .setTaskMips(cores).setTaskRamMb(ram).setTaskStorageMb(sto)
                    .setTaskBwMbps(bw).setTaskLength(len)
                    .setVmMips(fleet.mips).setVmRamMb(fleet.ramMb)
                    .setVmStorageMb(fleet.storageMb).setVmBwMbps(fleet.bwMbps)
                    .setCapacityNormalizedBalance(true);
            SamogaEngine.Config c = new SamogaEngine.Config();
            c.algorithmMode = mode;
            c.populationSize = 20;
            c.maxGenerations = 300;
            c.maxEvaluations = 3000;
            c.starvationThreshold = 3;
            c.convergenceWindow = 10_000;
            c.seed = 5L;
            c.verbose = false;
            c.eligibleVms = allowed;
            SamogaEngine engine = new SamogaEngine(tasks, 10, obj, c);
            DecimalEncoder best = engine.optimize();
            assertEquals(0, CapacityModel.violations(best.getChromosome(), allowed), mode.name());
            assertEquals(3000, engine.getObjectiveEvaluationCount(), mode.name());
        }
    }

    @Test
    void capacityNormalizedBalanceEqualsRawBalanceForEqualCapacities() {
        int tasks = 30, vms = 5;
        Random r = new Random(2);
        int[] chrom = new int[tasks];
        double[] ram = new double[tasks], sto = new double[tasks], bw = new double[tasks];
        long[] len = new long[tasks];
        for (int t = 0; t < tasks; t++) {
            chrom[t] = r.nextInt(vms);
            ram[t] = r.nextDouble() * 1000; sto[t] = r.nextDouble() * 1000;
            bw[t] = r.nextDouble() * 100; len[t] = 100 + r.nextInt(900);
        }
        double[] mips = {1000, 2000, 1000, 4000, 2000};
        double[] cap = new double[vms];
        Arrays.fill(cap, 4096);
        var raw = CompositeFitnessMetric.computeDetailed(chrom, ram, sto, bw, len, mips, vms,
                null, 0.4, 0.2, 0.15, 0.15, 0.1);
        var norm = CompositeFitnessMetric.computeDetailed(chrom, ram, sto, bw, len, mips, vms,
                null, cap, cap, cap, 0.4, 0.2, 0.15, 0.15, 0.1);
        assertEquals(raw.ramCV, norm.ramCV, 1e-12);
        assertEquals(raw.storageCV, norm.storageCV, 1e-12);
        assertEquals(raw.bwCV, norm.bwCV, 1e-12);

        double[] unequal = {2048, 4096, 2048, 8192, 4096};
        var het = CompositeFitnessMetric.computeDetailed(chrom, ram, sto, bw, len, mips, vms,
                null, unequal, unequal, unequal, 0.4, 0.2, 0.15, 0.15, 0.1);
        assertNotEquals(raw.ramCV, het.ramCV, 1e-6);
    }

    private static double[] col(double[][] m, int c) {
        double[] out = new double[m.length];
        for (int i = 0; i < m.length; i++) out[i] = m[i][c];
        return out;
    }
}
