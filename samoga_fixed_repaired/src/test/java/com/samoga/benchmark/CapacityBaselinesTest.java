package com.samoga.benchmark;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CapacityBaselinesTest {

    @Test
    void roundRobinSkipsVmsThatDoNotFit() {
        boolean[][] fits = {{true, true, true}, {true, false, true}, {true, true, true}};
        assertArrayEquals(new int[] {0, 2, 0}, CapacityBaselines.roundRobin(3, 3, fits));
        assertArrayEquals(new int[] {0, 1, 2}, CapacityBaselines.roundRobin(3, 3, null));
    }

    @Test
    void minMinMatchesTheExistingVersionWithoutLimits() {
        long[] lengths = {900, 100, 400, 250, 700, 50};
        double[] mips = {1000, 2000, 500};
        assertArrayEquals(CanonicalBenchmark.minMin(lengths, mips),
                CapacityBaselines.minMin(lengths, mips, null));
    }

    @Test
    void minMinOnlyUsesVmsThatFit() {
        boolean[][] fits = {{true, false}, {true, true}};
        assertArrayEquals(new int[] {0, 1},
                CapacityBaselines.minMin(new long[] {100, 200}, new double[] {100, 1000}, fits));
    }

    @Test
    void taskThatFitsNowhereIsRejected() {
        boolean[][] fits = {{false, false}};
        assertThrows(IllegalArgumentException.class, () -> CapacityBaselines.roundRobin(1, 2, fits));
        assertThrows(IllegalArgumentException.class,
                () -> CapacityBaselines.minMin(new long[] {1}, new double[] {1, 1}, fits));
    }
}
