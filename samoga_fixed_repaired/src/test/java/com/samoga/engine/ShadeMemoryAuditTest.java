package com.samoga.engine;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ShadeMemoryAuditTest {

    @Test
    void verifiesRealArchiveUpdate() {
        ShadeArchive archive = new ShadeArchive(3, new Random(77));

        double[] crBefore = archive.getCrHistory();
        double[] mrBefore = archive.getMrHistory();
        int commitsBefore = archive.getCommitCount();

        archive.recordSuccess(0.4, 0.04, 2.0);
        archive.recordSuccess(0.8, 0.08, 1.0);
        archive.commitGeneration();

        assertEquals(
                ShadeMemoryAudit.Status.PASS,
                ShadeMemoryAudit.verify(
                        crBefore, mrBefore,
                        archive.getCrHistory(), archive.getMrHistory(),
                        commitsBefore, archive.getCommitCount(),
                        List.of(0.4, 0.8),
                        List.of(0.04, 0.08),
                        List.of(2.0, 1.0)));
    }

    @Test
    void verifiesGenerationWithoutImprovement() {
        ShadeArchive archive = new ShadeArchive(3, new Random(77));

        double[] crBefore = archive.getCrHistory();
        double[] mrBefore = archive.getMrHistory();
        int commitsBefore = archive.getCommitCount();

        archive.commitGeneration();

        assertEquals(
                ShadeMemoryAudit.Status.PASS,
                ShadeMemoryAudit.verify(
                        crBefore, mrBefore,
                        archive.getCrHistory(), archive.getMrHistory(),
                        commitsBefore, archive.getCommitCount(),
                        List.of(), List.of(), List.of()));
    }

    @Test
    void detectsCorruptedMemoryValue() {
        ShadeArchive archive = new ShadeArchive(3, new Random(77));

        double[] crBefore = archive.getCrHistory();
        double[] mrBefore = archive.getMrHistory();
        int commitsBefore = archive.getCommitCount();

        archive.recordSuccess(0.4, 0.04, 1.0);
        archive.commitGeneration();

        double[] corrupted = archive.getCrHistory();
        corrupted[0] = 0.9;

        assertEquals(
                ShadeMemoryAudit.Status.MISMATCH,
                ShadeMemoryAudit.verify(
                        crBefore, mrBefore,
                        corrupted, archive.getMrHistory(),
                        commitsBefore, archive.getCommitCount(),
                        List.of(0.4),
                        List.of(0.04),
                        List.of(1.0)));
    }

    @Test
    void detectsUnexpectedChangeToAnotherSlot() {
        ShadeArchive archive = new ShadeArchive(3, new Random(77));

        double[] crBefore = archive.getCrHistory();
        double[] mrBefore = archive.getMrHistory();
        int commitsBefore = archive.getCommitCount();

        archive.recordSuccess(0.4, 0.04, 1.0);
        archive.commitGeneration();

        double[] corrupted = archive.getMrHistory();
        corrupted[2] = 0.2;

        assertEquals(
                ShadeMemoryAudit.Status.MISMATCH,
                ShadeMemoryAudit.verify(
                        crBefore, mrBefore,
                        archive.getCrHistory(), corrupted,
                        commitsBefore, archive.getCommitCount(),
                        List.of(0.4),
                        List.of(0.04),
                        List.of(1.0)));
    }

    @Test
    void detectsMissingEvidence() {
        assertEquals(
                ShadeMemoryAudit.Status.INSUFFICIENT_EVIDENCE,
                ShadeMemoryAudit.verify(
                        new double[]{0.5},
                        new double[]{0.05},
                        new double[]{0.4},
                        new double[]{0.04},
                        0, 1,
                        List.of(0.4),
                        List.of(),
                        List.of(1.0)));
    }

    @Test
    void verifiesCircularMemoryWraparound() {
        ShadeArchive archive = new ShadeArchive(2, new Random(77));

        for (int generation = 0; generation < 5; generation++) {
            double[] crBefore = archive.getCrHistory();
            double[] mrBefore = archive.getMrHistory();
            int commitsBefore = archive.getCommitCount();

            double cr = 0.3 + generation * 0.1;
            double mr = 0.03 + generation * 0.01;

            archive.recordSuccess(cr, mr, 1.0);
            archive.commitGeneration();

            assertEquals(
                    ShadeMemoryAudit.Status.PASS,
                    ShadeMemoryAudit.verify(
                            crBefore, mrBefore,
                            archive.getCrHistory(), archive.getMrHistory(),
                            commitsBefore, archive.getCommitCount(),
                            List.of(cr),
                            List.of(mr),
                            List.of(1.0)));
        }
    }
}
