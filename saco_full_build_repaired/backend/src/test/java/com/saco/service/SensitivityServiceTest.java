package com.saco.service;

import com.saco.model.ComparisonModels.Run;
import com.saco.model.SensitivityModels.*;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SensitivityServiceTest {

    /** Three settings around 0.5, `step` apart, with some noise between seeds. */
    private static AlgorithmSensitivity algorithm(String name, double step, double noise) {
        Random random = new Random(name.hashCode());
        List<SettingResult> settings = new ArrayList<>();
        for (int s = 0; s < 3; s++) {
            SettingResult row = new SettingResult();
            row.setting = "setting " + s;
            for (int seed = 0; seed < 10; seed++) {
                Run run = new Run();
                run.fitness = 0.5 + s * step + noise * random.nextGaussian();
                row.runs.add(run);
            }
            row.meanFitness = row.runs.stream().mapToDouble(r -> r.fitness).average().orElseThrow();
            settings.add(row);
        }
        return SensitivityService.summarize(name, name, settings);
    }

    @Test
    void rangeAndAverageLossComeFromTheMeans() {
        AlgorithmSensitivity a = algorithm("A", 0.1, 0);
        assertEquals(0, a.best);
        assertEquals(2, a.worst);
        assertEquals(0.2, a.range, 1e-12);
        assertEquals(0.1, a.averageLoss, 1e-12);
    }

    @Test
    void conclusionSeparatesClearGapsFromChance() {
        String text = SensitivityService.conclusion(List.of(algorithm("Steady", 0.001, 0.0001),
                algorithm("Touchy", 0.1, 0.0001), algorithm("Noisy", 0.0012, 0.02)));
        assertTrue(text.startsWith("Steady moves least"), text);
        assertTrue(text.contains("clearly less than Touchy"), text);

        text = SensitivityService.conclusion(List.of(
                algorithm("One", 0, 0.01), algorithm("Two", 0, 0.01)));
        assertTrue(text.contains("could be chance"), text);

        assertEquals("Changing the settings made no difference on this workload.",
                SensitivityService.conclusion(List.of(algorithm("A", 0, 0), algorithm("B", 0, 0))));
    }
}
