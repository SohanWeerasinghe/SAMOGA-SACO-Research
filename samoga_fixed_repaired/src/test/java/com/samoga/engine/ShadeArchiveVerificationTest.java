package com.samoga.engine;

import org.junit.jupiter.api.Test;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class ShadeArchiveVerificationTest {

    private static final double EPS = 1e-10;

    @Test
    void weightedLehmerUpdateMatchesIndependentCalculation() {
        ShadeArchive archive = new ShadeArchive(3, new Random(77));

        archive.recordSuccess(0.2, 0.02, 1.0);
        archive.recordSuccess(0.8, 0.08, 3.0);
        archive.commitGeneration();

        // Weighted Lehmer mean: sum(w*x*x) / sum(w*x)
        double expectedCr =
            (1.0 * 0.2 * 0.2 + 3.0 * 0.8 * 0.8) /
            (1.0 * 0.2 + 3.0 * 0.8);

        double expectedMr =
            (1.0 * 0.02 * 0.02 + 3.0 * 0.08 * 0.08) /
            (1.0 * 0.02 + 3.0 * 0.08);

        assertEquals(expectedCr, archive.getCrHistory()[0], EPS);
        assertEquals(expectedMr, archive.getMrHistory()[0], EPS);

        assertEquals(0.5, archive.getCrHistory()[1], EPS);
        assertEquals(0.05, archive.getMrHistory()[1], EPS);
    }

    @Test
    void noSuccessLeavesHistoryUnchanged() {
        ShadeArchive archive = new ShadeArchive(3, new Random(77));

        double[] beforeCr = archive.getCrHistory();
        double[] beforeMr = archive.getMrHistory();

        archive.commitGeneration();

        assertArrayEquals(beforeCr, archive.getCrHistory());
        assertArrayEquals(beforeMr, archive.getMrHistory());
    }

    @Test
    void nonImprovingOffspringDoesNotUpdateHistory() {
        ShadeArchive archive = new ShadeArchive(3, new Random(77));

        archive.recordSuccess(0.8, 0.1, 0.0);
        archive.recordSuccess(0.8, 0.1, -2.0);
        archive.commitGeneration();

        assertEquals(0.5, archive.getCrHistory()[0], EPS);
        assertEquals(0.05, archive.getMrHistory()[0], EPS);
    }

    @Test
    void circularMemoryOverwritesOldestEntry() {
        ShadeArchive archive = new ShadeArchive(2, new Random(77));

        archive.recordSuccess(0.2, 0.02, 1.0);
        archive.commitGeneration();

        archive.recordSuccess(0.4, 0.04, 1.0);
        archive.commitGeneration();

        archive.recordSuccess(0.8, 0.08, 1.0);
        archive.commitGeneration();

        assertEquals(0.8, archive.getCrHistory()[0], EPS);
        assertEquals(0.4, archive.getCrHistory()[1], EPS);
        assertEquals(0.08, archive.getMrHistory()[0], EPS);
        assertEquals(0.04, archive.getMrHistory()[1], EPS);
    }

    @Test
    void sampledParametersStayWithinBounds() {
        ShadeArchive archive = new ShadeArchive(5, new Random(77));

        for (int i = 0; i < 1000; i++) {
            double cr = archive.sampleCrossoverRate();
            double mr = archive.sampleMutationRate();

            assertTrue(cr >= 0.05 && cr <= 0.95);
            assertTrue(mr >= 0.001 && mr <= 0.30);
        }
    }
    @Test
void commitCountRemainsCorrectAfterWraparound() {
    ShadeArchive archive = new ShadeArchive(2, new Random(77));

    assertEquals(0, archive.getCommitCount());

    for (int i = 1; i <= 5; i++) {
        archive.recordSuccess(0.4, 0.04, 1.0);
        archive.commitGeneration();

        assertEquals(i, archive.getCommitCount());
    }

    archive.commitGeneration();

    assertEquals(5, archive.getCommitCount());
}	
}
