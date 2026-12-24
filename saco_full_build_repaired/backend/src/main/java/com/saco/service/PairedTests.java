package com.saco.service;

import org.apache.commons.math3.special.Beta;
import org.apache.commons.math3.special.Erf;
import org.apache.commons.math3.special.Gamma;

import java.util.Arrays;
import java.util.Comparator;

/**
 * Paired t-test, Wilcoxon signed-rank test and Holm correction. These are the
 * same calculations as SciPy, which samoga_fixed_repaired/scripts/run_comparison.py uses.
 */
public final class PairedTests {

    private PairedTests() { }

    public static double mean(double[] values) {
        return Arrays.stream(values).average().orElse(Double.NaN);
    }

    /** Sample standard deviation (n - 1). */
    public static double sd(double[] values) {
        if (values.length < 2) return 0;
        double mean = mean(values), sum = 0;
        for (double v : values) sum += (v - mean) * (v - mean);
        return Math.sqrt(sum / (values.length - 1));
    }

    /** Two-sided p-value of the paired t-test on the differences. */
    public static double tTest(double[] differences) {
        int n = differences.length;
        double mean = mean(differences), sd = sd(differences);
        if (sd == 0) return mean == 0 ? 1 : 0;
        double t = mean / (sd / Math.sqrt(n));
        double df = n - 1;
        return Beta.regularizedBeta(df / (df + t * t), df / 2, 0.5);
    }

    /**
     * Two-sided p-value of the Wilcoxon signed-rank test. Exact when no
     * difference is zero or tied, otherwise the normal approximation.
     */
    public static double wilcoxon(double[] differences) {
        double[] d = Arrays.stream(differences).filter(x -> x != 0).toArray();
        int n = d.length;
        if (n == 0) return 1;

        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) order[i] = i;
        Arrays.sort(order, Comparator.comparingDouble(i -> Math.abs(d[i])));

        double wPlus = 0, tied = 0;
        boolean ties = false;
        for (int i = 0; i < n; ) {
            int j = i;
            while (j + 1 < n && Math.abs(d[order[j + 1]]) == Math.abs(d[order[i]])) j++;
            if (j > i) ties = true;
            double group = j - i + 1;
            tied += group * group * group - group;
            double rank = (i + j) / 2.0 + 1;
            for (int k = i; k <= j; k++) if (d[order[k]] > 0) wPlus += rank;
            i = j + 1;
        }

        if (!ties && n == differences.length && n <= 60) {
            int total = n * (n + 1) / 2;
            double[] counts = new double[total + 1];
            counts[0] = 1;
            for (int r = 1; r <= n; r++)
                for (int s = total; s >= r; s--) counts[s] += counts[s - r];
            int w = (int) Math.round(Math.min(wPlus, total - wPlus));
            double tail = 0;
            for (int s = 0; s <= w; s++) tail += counts[s];
            return Math.min(1, 2 * tail / Math.pow(2, n));
        }
        double mu = n * (n + 1) / 4.0;
        double sigma = Math.sqrt(n * (n + 1) * (2 * n + 1) / 24.0 - tied / 48);
        double z = Math.abs(wPlus - mu) / sigma;
        return z == 0 ? 1 : Erf.erfc(z / Math.sqrt(2));
    }

    /**
     * p-value of the Friedman test: do the settings differ at all? Takes the
     * results of one setting per row, with the seeds in the same order.
     */
    public static double friedman(double[][] settings) {
        int k = settings.length, n = settings[0].length;
        double[] rankSums = new double[k];
        double tied = 0;
        for (int seed = 0; seed < n; seed++)
            for (int i = 0; i < k; i++) {
                int smaller = 0, equal = 0;
                for (double[] other : settings) {
                    double d = other[seed] - settings[i][seed];
                    if (Math.abs(d) < 1e-12) equal++;
                    else if (d < 0) smaller++;
                }
                rankSums[i] += smaller + (equal + 1) / 2.0;
                tied += equal * equal - 1;   // adds up to t^3 - t for a group of t
            }
        double correction = 1 - tied / ((double) n * k * (k * k - 1));
        if (correction <= 0) return 1;       // every setting gave the same result
        double squares = Arrays.stream(rankSums).map(r -> r * r).sum();
        double chi2 = (12 * squares / (n * k * (k + 1.0)) - 3.0 * n * (k + 1)) / correction;
        return Gamma.regularizedGammaQ((k - 1) / 2.0, Math.max(0, chi2) / 2);
    }

    /** Holm correction for testing several pairs at once. */
    public static double[] holm(double[] pValues) {
        Integer[] order = new Integer[pValues.length];
        for (int i = 0; i < order.length; i++) order[i] = i;
        Arrays.sort(order, Comparator.comparingDouble(i -> pValues[i]));
        double[] adjusted = new double[pValues.length];
        double previous = 0;
        for (int rank = 0; rank < order.length; rank++) {
            previous = Math.min(1, Math.max(previous, (order.length - rank) * pValues[order[rank]]));
            adjusted[order[rank]] = previous;
        }
        return adjusted;
    }
}
