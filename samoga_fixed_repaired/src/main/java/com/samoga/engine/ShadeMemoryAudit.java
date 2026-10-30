package com.samoga.engine;

import java.util.List;

/**
 * Independent verification of SHADE-style memory updates.
 *
 * Does not call ShadeArchive's weightedLehmerMean method.
 */
public final class ShadeMemoryAudit {

    public enum Status {
        PASS,
        MISMATCH,
        INSUFFICIENT_EVIDENCE
    }

    private static final double TOLERANCE = 1e-10;

    private ShadeMemoryAudit() {
    }

    public static Status verify(
            double[] crBefore,
            double[] mrBefore,
            double[] crAfter,
            double[] mrAfter,
            int commitsBefore,
            int commitsAfter,
            List<Double> successfulCr,
            List<Double> successfulMr,
            List<Double> improvements) {

        if (crBefore == null || mrBefore == null
                || crAfter == null || mrAfter == null
                || successfulCr == null || successfulMr == null
                || improvements == null) {
            return Status.INSUFFICIENT_EVIDENCE;
        }

        int size = crBefore.length;

        if (size == 0
                || mrBefore.length != size
                || crAfter.length != size
                || mrAfter.length != size
                || successfulCr.size() != successfulMr.size()
                || successfulCr.size() != improvements.size()
                || commitsBefore < 0
                || commitsAfter < 0) {
            return Status.INSUFFICIENT_EVIDENCE;
        }

        for (int i = 0; i < size; i++) {
            if (!Double.isFinite(crBefore[i])
                    || !Double.isFinite(mrBefore[i])
                    || !Double.isFinite(crAfter[i])
                    || !Double.isFinite(mrAfter[i])) {
                return Status.INSUFFICIENT_EVIDENCE;
            }
        }

        if (successfulCr.isEmpty()) {
            return commitsAfter == commitsBefore
                    && equalArrays(crBefore, crAfter)
                    && equalArrays(mrBefore, mrAfter)
                    ? Status.PASS
                    : Status.MISMATCH;
        }

        double crNumerator = 0.0;
        double crDenominator = 0.0;
        double mrNumerator = 0.0;
        double mrDenominator = 0.0;

        for (int i = 0; i < improvements.size(); i++) {
            double cr = successfulCr.get(i);
            double mr = successfulMr.get(i);
            double improvement = improvements.get(i);

            if (!Double.isFinite(cr)
                    || !Double.isFinite(mr)
                    || !Double.isFinite(improvement)
                    || improvement <= 0.0
                    || cr < 0.05 || cr > 0.95
                    || mr < 0.001 || mr > 0.30) {
                return Status.INSUFFICIENT_EVIDENCE;
            }

            crNumerator += improvement * cr * cr;
            crDenominator += improvement * cr;

            mrNumerator += improvement * mr * mr;
            mrDenominator += improvement * mr;
        }

        if (!Double.isFinite(crNumerator)
                || !Double.isFinite(crDenominator)
                || !Double.isFinite(mrNumerator)
                || !Double.isFinite(mrDenominator)
                || crDenominator <= 0.0
                || mrDenominator <= 0.0) {
            return Status.INSUFFICIENT_EVIDENCE;
        }

        double expectedCr = crNumerator / crDenominator;
        double expectedMr = mrNumerator / mrDenominator;

        if (commitsBefore == Integer.MAX_VALUE
                || !Double.isFinite(expectedCr)
                || !Double.isFinite(expectedMr)) {
            return Status.INSUFFICIENT_EVIDENCE;
        }

        if (commitsAfter != commitsBefore + 1) {
            return Status.MISMATCH;
        }

        int updatedSlot = commitsBefore % size;

        for (int i = 0; i < size; i++) {
            double requiredCr = i == updatedSlot ? expectedCr : crBefore[i];
            double requiredMr = i == updatedSlot ? expectedMr : mrBefore[i];

            if (!close(crAfter[i], requiredCr)
                    || !close(mrAfter[i], requiredMr)) {
                return Status.MISMATCH;
            }
        }

        return Status.PASS;
    }

    private static boolean equalArrays(double[] left, double[] right) {
        for (int i = 0; i < left.length; i++) {
            if (!close(left[i], right[i])) {
                return false;
            }
        }
        return true;
    }

    private static boolean close(double actual, double expected) {
        return Math.abs(actual - expected)
                <= TOLERANCE * Math.max(1.0, Math.abs(expected));
    }
}
