package com.samoga.parser;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class ResourceDemandModelTest {

    private static final int N = 20_000;

    @Test
    void sameRowAndSeedGiveSameValuesAndSeedChangesThem() {
        assertEquals(ResourceDemandModel.storageMb(42, 7), ResourceDemandModel.storageMb(42, 7), 0.0);
        assertEquals(ResourceDemandModel.bandwidthMbps(42, 7), ResourceDemandModel.bandwidthMbps(42, 7), 0.0);
        int differ = 0;
        for (long r = 1; r <= 100; r++)
            if (ResourceDemandModel.storageMb(r, 7) != ResourceDemandModel.storageMb(r, 8)) differ++;
        assertTrue(differ > 95);
    }

    @Test
    void valuesFollowTheStatedDistributionsAndBounds() {
        double[] sto = new double[N], bw = new double[N];
        for (int i = 0; i < N; i++) {
            sto[i] = ResourceDemandModel.storageMb(i + 1, 2026);
            bw[i] = ResourceDemandModel.bandwidthMbps(i + 1, 2026);
            assertTrue(sto[i] >= 100 && sto[i] <= 102_400);
            assertTrue(bw[i] >= 1 && bw[i] <= 1_000);
        }
        assertEquals(2048, median(sto), 2048 * 0.05);
        assertEquals(100, median(bw), 100 * 0.05);
        // log-sd close to 1 (central 50% of a normal spans 1.349 sigma)
        assertEquals(1.0, logIqr(sto) / 1.349, 0.05);
        assertEquals(1.0, logIqr(bw) / 1.349, 0.05);
    }

    @Test
    void storageAndBandwidthAreUncorrelated() {
        double[] a = new double[N], b = new double[N];
        for (int i = 0; i < N; i++) {
            a[i] = Math.log(ResourceDemandModel.storageMb(i + 1, 2026));
            b[i] = Math.log(ResourceDemandModel.bandwidthMbps(i + 1, 2026));
        }
        assertEquals(0.0, correlation(a, b), 0.03);
    }

    private static double median(double[] v) {
        double[] c = v.clone(); Arrays.sort(c); return c[c.length / 2];
    }

    private static double logIqr(double[] v) {
        double[] c = v.clone(); Arrays.sort(c);
        return Math.log(c[(int) (0.75 * c.length)]) - Math.log(c[(int) (0.25 * c.length)]);
    }

    private static double correlation(double[] x, double[] y) {
        double mx = Arrays.stream(x).average().orElse(0), my = Arrays.stream(y).average().orElse(0);
        double sxy = 0, sxx = 0, syy = 0;
        for (int i = 0; i < x.length; i++) {
            sxy += (x[i] - mx) * (y[i] - my); sxx += (x[i] - mx) * (x[i] - mx); syy += (y[i] - my) * (y[i] - my);
        }
        return sxy / Math.sqrt(sxx * syy);
    }
}
