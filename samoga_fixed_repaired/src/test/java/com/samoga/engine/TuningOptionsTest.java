package com.samoga.engine;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class TuningOptionsTest {

    @Test
    void defaultSpreadGivesTheSameDraws() {
        ShadeArchive a = new ShadeArchive(10, new Random(3));
        ShadeArchive b = new ShadeArchive(10, new Random(3));
        b.setMrSpread(0.1);
        for (int i = 0; i < 100; i++) assertEquals(a.sampleMutationRate(), b.sampleMutationRate());
    }

    @Test
    void smallerSpreadKeepsMrCloserToTheMemory() {
        ShadeArchive wide = new ShadeArchive(10, new Random(3));
        ShadeArchive narrow = new ShadeArchive(10, new Random(3));
        narrow.setMrSpread(0.01);
        double wideGap = 0, narrowGap = 0;
        for (int i = 0; i < 1000; i++) {
            wideGap += Math.abs(wide.sampleMutationRate() - 0.05);
            narrowGap += Math.abs(narrow.sampleMutationRate() - 0.05);
        }
        assertTrue(narrowGap < wideGap);
        assertThrows(IllegalArgumentException.class, () -> narrow.setMrSpread(0));
    }

    @Test
    void factorScalesTheAdaptiveRange() {
        assertEquals(0.10, FitnessAdaptiveRates.mutationRate(2, 1.5, 1), 1e-12);
        assertEquals(0.005, FitnessAdaptiveRates.mutationRate(2, 1.5, 1, 0.05), 1e-12);
        assertEquals(0.0005, FitnessAdaptiveRates.mutationRate(1, 1.5, 1, 0.05), 1e-12);
    }
}
