package com.saco.service;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class PairedTestsTest {

    private static final Path RESULTS = Path.of("../../results/equal-tuning");

    private static double[] fitness(String algorithm) throws IOException {
        Map<Integer, Double> bySeed = new TreeMap<>();
        for (String line : Files.readAllLines(RESULTS.resolve("results.csv"))) {
            String[] f = line.split(",");
            if (f[1].equals(algorithm)) bySeed.put(Integer.parseInt(f[2]), Double.parseDouble(f[4]));
        }
        return bySeed.values().stream().mapToDouble(d -> d).toArray();
    }

    /** The app must give the p-values published in results/equal-tuning. */
    @Test
    void matchesThePublishedEqualTuningTests() throws IOException {
        List<String[]> published = Files.readAllLines(RESULTS.resolve("paired_tests.csv")).stream()
                .map(l -> l.split(","))
                .filter(f -> f[0].startsWith("primary") && f[1].equals("fitness")).toList();
        assertEquals(3, published.size());

        double[] t = new double[3], w = new double[3];
        for (int i = 0; i < 3; i++) {
            double[] a = fitness(published.get(i)[2]), b = fitness(published.get(i)[3]);
            assertEquals(30, a.length);
            double[] d = new double[30];
            for (int k = 0; k < 30; k++) d[k] = a[k] - b[k];
            t[i] = PairedTests.tTest(d);
            w[i] = PairedTests.wilcoxon(d);
            assertEquals(Double.parseDouble(published.get(i)[12]), t[i], 1e-9);
            assertEquals(Double.parseDouble(published.get(i)[14]), w[i], 1e-9);
        }
        double[] tHolm = PairedTests.holm(t), wHolm = PairedTests.holm(w);
        for (int i = 0; i < 3; i++) {
            assertEquals(Double.parseDouble(published.get(i)[15]), tHolm[i], 1e-9);
            assertEquals(Double.parseDouble(published.get(i)[16]), wHolm[i], 1e-9);
        }
    }

    @Test
    void equalResultsAreNeverSignificant() {
        assertEquals(1, PairedTests.tTest(new double[10]));
        assertEquals(1, PairedTests.wilcoxon(new double[10]));
    }

    @Test
    void wilcoxonIsExactForSmallSamples() {
        // All five differences have the same sign: p = 2 / 2^5.
        assertEquals(0.0625, PairedTests.wilcoxon(new double[] {-1, -2, -3, -4, -5}), 1e-12);
    }

    @Test
    void wilcoxonWithTiesMatchesScipy() {
        // scipy.stats.wilcoxon with method "asymptotic" on the same numbers.
        assertEquals(0.020231306339527272, PairedTests.wilcoxon(
                new double[] {0.3, -0.1, 0.1, 0.2, 0.2, -0.2, 0.5, 0.4, 0, 0.1, 0.6, 0.3}), 1e-9);
    }

    @Test
    void friedmanMatchesScipy() {
        // scipy.stats.friedmanchisquare on the same numbers; one seed has a tie.
        double[][] settings = {{1.2, 2.5, 3.1, 0.7, 2.2, 1.9}, {1.5, 2.4, 3.6, 0.9, 2.2, 2.5},
                {0.8, 2.9, 3.9, 1.4, 2.8, 2.6}};
        assertEquals(0.08388899270179828, PairedTests.friedman(settings), 1e-9);
        assertEquals(1, PairedTests.friedman(new double[3][8]));
    }
}
