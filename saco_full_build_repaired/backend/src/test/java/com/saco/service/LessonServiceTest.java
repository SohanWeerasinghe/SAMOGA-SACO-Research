package com.saco.service;

import com.saco.model.LessonModels.*;
import com.saco.model.Models.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class LessonServiceTest {

    private final LessonService service = new LessonService();

    private static LessonRequest request(String algorithm, long seed, int generation, boolean capacityAware) {
        Random random = new Random(seed);
        OptimizeRequest w = new OptimizeRequest();
        w.tasks = new ArrayList<>();
        w.vms = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            TaskPayload t = new TaskPayload();
            t.id = "T" + i;
            t.cpuCores = 1.0 + random.nextInt(4);
            t.ramMb = 1024 * (1 + random.nextInt(4));
            t.storageMb = 1000;
            t.bandwidthMbps = 10;
            t.lengthMI = 1000 * (1 + random.nextInt(9));
            w.tasks.add(t);
        }
        for (int i = 0; i < 4; i++) {
            VmPayload v = new VmPayload();
            v.id = "VM" + i;
            v.mips = 1000 * (i + 1);
            v.cpuCores = 2.0 * (i + 1);
            v.ramMb = 4096 * (i + 1);
            v.storageMb = 100000;
            v.bandwidthMbps = 1000;
            w.vms.add(v);
        }
        w.algorithmMode = algorithm;
        w.populationSize = 10;
        w.seed = seed;
        w.capacityAware = capacityAware;
        LessonRequest req = new LessonRequest();
        req.workload = w;
        req.generation = generation;
        return req;
    }

    /** explain() itself compares every schedule with the engine and fails when one differs. */
    @ParameterizedTest
    @ValueSource(strings = {"SHADE", "FIXED", "FITNESS_ADAPTIVE"})
    void everyStepIsWhatTheEngineDid(String algorithm) {
        for (long seed = 1; seed <= 20; seed++) {
            for (int generation : new int[] {1, 2, 7, LessonService.MAX_GENERATION}) {
                for (boolean capacityAware : new boolean[] {false, true}) {
                    Lesson lesson = service.explain(request(algorithm, seed, generation, capacityAware));
                    assertEquals(10 + 9 * generation, lesson.checkedSchedules);
                    assertEquals(generation + 1, lesson.history.size());
                    assertEquals(1, lesson.kept.size());
                    assertEquals(9, lesson.children.size());
                    lesson.children.forEach(c -> stepsLeadToTheResult(lesson, c));
                    memoryChangesOnlyInItsSlot(lesson);
                }
            }
        }
    }

    /** Repeats the written steps by hand. */
    private static void stepsLeadToTheResult(Lesson lesson, Child c) {
        Schedule a = lesson.population.get(c.parentA), b = lesson.population.get(c.parentB);
        for (int drawn : c.drawnA) assertTrue(a.fitness <= lesson.population.get(drawn).fitness);
        int[] schedule = a.vms.clone();
        for (int t = 0; t < schedule.length; t++)
            if (c.crossed && c.fromB[t]) schedule[t] = b.vms[t];
        assertArrayEquals(schedule, c.afterCrossover);
        for (Mutation m : c.mutations) {
            assertEquals(schedule[m.task], m.from);
            schedule[m.task] = m.to;
        }
        for (Mutation m : c.repairs) {
            assertEquals(schedule[m.task], m.from);
            schedule[m.task] = m.to;
        }
        assertArrayEquals(schedule, c.result.vms);
        double sum = 0;
        for (int i = 0; i < 5; i++) sum += lesson.terms.get(i).weight * c.result.parts[i];
        assertEquals(c.result.fitness, sum, 1e-12);
        assertEquals(longest(lesson, a) / a.parts[0], longest(lesson, c.result) / c.result.parts[0], 1e-9);
        Schedule next = lesson.next.get(lesson.kept.size() + lesson.children.indexOf(c));
        assertEquals(c.better ? c.result.fitness : a.fitness, next.fitness);
        assertEquals(c.better, c.result.fitness < a.fitness);
    }

    /** The time at which the last VM is ready. */
    private static double longest(Lesson lesson, Schedule s) {
        double[] load = new double[lesson.vms.size()];
        for (int t = 0; t < s.vms.length; t++) load[s.vms[t]] += lesson.seconds[t][s.vms[t]];
        return Arrays.stream(load).max().orElseThrow();
    }

    private static void memoryChangesOnlyInItsSlot(Lesson lesson) {
        if (!lesson.algorithm.equals("SHADE")) {
            assertNull(lesson.memory);
            return;
        }
        Memory m = lesson.memory;
        assertEquals(lesson.children.stream().anyMatch(c -> c.better), m.slot != null);
        for (int i = 0; i < m.crBefore.length; i++) {
            if (m.slot != null && m.slot == i) continue;
            assertEquals(m.crBefore[i], m.crAfter[i]);
            assertEquals(m.mrBefore[i], m.mrAfter[i]);
        }
    }

    @Test
    void unsuitableRequestsAreRejected() {
        LessonRequest late = request("SHADE", 1, LessonService.MAX_GENERATION + 1, false);
        assertThrows(IllegalArgumentException.class, () -> service.explain(late));
        LessonRequest large = request("SHADE", 1, 1, false);
        for (int i = 0; i < 13; i++) large.workload.tasks.add(large.workload.tasks.get(0));
        assertThrows(IllegalArgumentException.class, () -> service.explain(large));
        LessonRequest noSeed = request("SHADE", 1, 1, false);
        noSeed.workload.seed = null;
        assertThrows(IllegalArgumentException.class, () -> service.explain(noSeed));
    }
}
