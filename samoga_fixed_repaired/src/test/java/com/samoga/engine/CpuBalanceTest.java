package com.samoga.engine;

import com.samoga.encoder.DecimalEncoder;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CpuBalanceTest {

    /** Two VMs, the second twice as large. Tasks 0 and 1 go to VM 0, task 2 to VM 1. */
    private static MultiResourceObjective objective() {
        return new MultiResourceObjective(3, 2)
                .setTaskRamMb(new double[] {1, 1, 4}).setTaskStorageMb(new double[] {1, 1, 4})
                .setTaskBwMbps(new double[] {1, 1, 4}).setTaskLength(new long[] {1000, 1000, 4000})
                .setTaskCores(new double[] {1, 2, 2})
                .setVmMips(new double[] {1000, 2000}).setVmCores(new double[] {1, 2})
                .setVmRamMb(new double[] {1, 2}).setVmStorageMb(new double[] {1, 2})
                .setVmBwMbps(new double[] {1, 2}).setCapacityNormalizedBalance(true);
    }

    private static DecimalEncoder schedule() {
        DecimalEncoder s = new DecimalEncoder(3, 2);
        s.forceAssign(0, 0);
        s.forceAssign(1, 0);
        s.forceAssign(2, 1);
        return s;
    }

    @Test
    void measuresRequestedCoresPerVmSize() {
        // Requested cores / VM cores: 3/1 and 2/2, so mean 2 and deviation 1.
        assertEquals(0.5, objective().evaluateDetailed(schedule()).cpuImbalance, 1e-12);
        // Without VM sizes: 3 and 2, so mean 2.5 and deviation 0.5.
        assertEquals(0.2, objective().setCapacityNormalizedBalance(false)
                .evaluateDetailed(schedule()).cpuImbalance, 1e-12);
    }

    @Test
    void mainFormulaIgnoresIt() {
        double with = objective().evaluate(schedule());
        double without = objective().setTaskCores(null).evaluate(schedule());
        assertEquals(without, with);
        assertTrue(Double.isNaN(objective().setTaskCores(null).evaluateDetailed(schedule()).cpuImbalance));
    }

    @Test
    void proposalFormulaCountsIt() {
        // Finish times 2 s and 2 s, 6000 MI on 3000 MIPS: normalised makespan 1.
        // RAM, storage and bandwidth are 2/1 and 4/2, perfectly balanced.
        MultiResourceObjective o = objective().setWeights(0.5, 0.125, 0.125, 0.125, 0.125, 0);
        assertEquals(0.5 + 0.125 * 0.5, o.evaluate(schedule()), 1e-12);
        assertEquals(o.evaluate(schedule()), o.stability(schedule(), 0, 2, 1).meanFitnessNoisy, 1e-12);
    }

    @Test
    void refusesTheWeightWithoutCores() {
        MultiResourceObjective o = objective().setTaskCores(null)
                .setWeights(0.5, 0.125, 0.125, 0.125, 0.125, 0);
        assertThrows(IllegalStateException.class, () -> o.evaluate(schedule()));
        assertThrows(IllegalArgumentException.class, () -> o.setWeights(0.5, 0.5, 0.5, 0, 0, 0));
    }
}
