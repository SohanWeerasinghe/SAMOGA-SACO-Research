package com.saco;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saco.model.ComparisonModels.*;
import com.saco.model.Models.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
class ComparisonApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    static ComparisonRequest request() {
        OptimizeRequest w = new OptimizeRequest();
        w.tasks = new ArrayList<>();
        w.vms = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            TaskPayload t = new TaskPayload();
            t.id = "t" + i;
            t.cpuCores = 1.0 + i % 4;
            t.cpuRequest = t.cpuCores;
            t.ramMb = 512 + 137 * (i % 7);
            t.storageMb = 1000 + 311 * (i % 5);
            t.bandwidthMbps = 10 + 7 * (i % 6);
            t.lengthMI = 1000 + 997L * (i % 11);
            w.tasks.add(t);
        }
        for (int j = 0; j < 5; j++) {
            VmPayload v = new VmPayload();
            v.id = "vm" + j;
            v.cpuCores = j < 2 ? 2.0 : 4.0;   // the largest tasks do not fit the first two
            v.mips = 1000 + 500 * j;
            v.ramMb = 8192;
            v.storageMb = 100000;
            v.bandwidthMbps = 1000;
            w.vms.add(v);
        }
        w.populationSize = 20;
        w.maxEvaluations = 500;
        w.capacityAware = true;
        ComparisonRequest req = new ComparisonRequest();
        req.workload = w;
        req.tuningSeeds = 3;
        req.testSeeds = 8;
        return req;
    }

    private String start(ComparisonRequest req) throws Exception {
        String body = mvc.perform(post("/api/v1/comparisons")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("id").asText();
    }

    private ComparisonStatus poll(String id) throws Exception {
        return mapper.readValue(mvc.perform(get("/api/v1/comparisons/" + id))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString(), ComparisonStatus.class);
    }

    private ComparisonStatus finish(String id) throws Exception {
        for (int i = 0; i < 600; i++) {
            ComparisonStatus s = poll(id);
            if (!"RUNNING".equals(s.status)) return s;
            Thread.sleep(50);
        }
        return fail("Comparison did not finish");
    }

    private void expectBadRequest(ComparisonRequest req) throws Exception {
        mvc.perform(post("/api/v1/comparisons")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isString());
    }

    @Test
    void everyAlgorithmGetsTheSameTreatment() throws Exception {
        ComparisonStatus s = finish(start(request()));
        assertEquals("COMPLETE", s.status, s.error);
        assertEquals(3 * 6 * 3 + 3 * 8, s.totalRuns);
        assertEquals(s.totalRuns, s.completedRuns);

        ComparisonResult r = s.result;
        assertEquals(500, r.evaluationsPerRun);
        assertEquals(3, r.algorithms.size());
        for (AlgorithmResult a : r.algorithms) {
            assertEquals(r.testSeeds, a.runs.stream().map(x -> x.seed).toList());
            List<TuningResult> tried = r.tuning.stream()
                    .filter(t -> t.algorithm.equals(a.algorithm)).toList();
            assertEquals(6, tried.size());
            TuningResult chosen = tried.stream().filter(t -> t.chosen).findFirst().orElseThrow();
            assertEquals(1, tried.stream().filter(t -> t.chosen).count());
            assertEquals(chosen.setting, a.setting);
            assertTrue(tried.stream().allMatch(t -> t.meanFitness >= chosen.meanFitness));
        }
        assertEquals(3, r.pairs.size());
        for (PairResult p : r.pairs)
            assertEquals(8, p.aBetterSeeds + p.bBetterSeeds + p.ties);
        assertEquals(2, r.baselines.size());
        assertFalse(r.conclusion.isBlank());
    }

    private static CostModel cost(double weight, double... prices) {
        CostModel cost = new CostModel();
        cost.weight = weight;
        cost.pricesPerHour = prices;
        return cost;
    }

    @Test
    void costIsReportedAndCanBeWeighted() throws Exception {
        ComparisonRequest req = request();
        ComparisonResult plain = finish(start(req)).result;
        assertNull(plain.algorithms.get(0).runs.get(0).parts);

        double[] prices = {0.04, 0.07, 0.10, 0.13, 0.17};
        req.cost = cost(0, prices);
        ComparisonResult reported = finish(start(req)).result;
        req.cost = cost(0.5, prices);
        ComparisonResult weighted = finish(start(req)).result;

        double[] w = {0.40, 0.20, 0.15, 0.15, 0.10};
        for (int a = 0; a < 3; a++)
            for (int i = 0; i < 8; i++) {
                Run same = reported.algorithms.get(a).runs.get(i);
                assertEquals(plain.algorithms.get(a).runs.get(i).fitness, same.fitness);
                Run run = weighted.algorithms.get(a).runs.get(i);
                double sum = 0;
                for (int p = 0; p < 5; p++) sum += w[p] * run.parts[p];
                assertEquals(0.5 * sum + 0.5 * run.parts[5], run.fitness, 1e-12);
                assertTrue(run.parts[5] >= 1 - 1e-12);
                // Cost and its part are the same number on two scales.
                assertEquals(same.cost / same.parts[5], run.cost / run.parts[5], 1e-9);
            }
        assertTrue(meanCost(weighted) < meanCost(reported), "A cost weight should lower the cost");
        assertEquals(reported.baselines.get(0).cost, weighted.baselines.get(0).cost);
    }

    private static double meanCost(ComparisonResult r) {
        return r.algorithms.stream().flatMap(a -> a.runs.stream()).mapToDouble(x -> x.cost).average().orElseThrow();
    }

    @Test
    void costOfAScheduleIsBusyTimeTimesPrice() throws Exception {
        ComparisonRequest req = request();
        req.workload.capacityAware = false;
        req.cost = cost(0.2, 1, 2, 3, 4, 5);
        ComparisonResult r = finish(start(req)).result;
        double expected = 0;   // Round-Robin puts task i on VM i % 5
        for (int i = 0; i < 40; i++)
            expected += req.workload.tasks.get(i).lengthMI / req.workload.vms.get(i % 5).mips / 3600 * (1 + i % 5);
        assertEquals(expected, r.baselines.get(0).cost, 1e-12);
    }

    @Test
    void unsuitablePricesAreRejected() throws Exception {
        for (CostModel wrong : List.of(cost(1.5, 1, 1, 1, 1, 1), cost(0.5, 1, 1), cost(0.5, 1, 1, 0, 1, 1))) {
            ComparisonRequest req = request();
            req.cost = wrong;
            expectBadRequest(req);
        }
    }

    @Test
    void repeatingGivesTheSameNumbers() throws Exception {
        ComparisonResult a = finish(start(request())).result;
        ComparisonResult b = finish(start(request())).result;
        a.runtimeMs = b.runtimeMs = 0;
        assertEquals(mapper.writeValueAsString(a), mapper.writeValueAsString(b));
    }

    @Test
    void loadCanBeBalancedByVmSize() throws Exception {
        ComparisonRequest req = request();
        for (int j = 0; j < 5; j++) req.workload.vms.get(j).ramMb = 4096 * (j + 1);
        ComparisonResult raw = finish(start(req)).result;
        req.workload.balanceByVmSize = true;
        ComparisonResult bySize = finish(start(req)).result;
        assertFalse(raw.balanceByVmSize);
        assertTrue(bySize.balanceByVmSize);
        // Round-Robin builds the same schedule both times; only its score changes.
        assertEquals(raw.baselines.get(0).makespan, bySize.baselines.get(0).makespan);
        assertNotEquals(raw.baselines.get(0).fitness, bySize.baselines.get(0).fitness);
    }

    /** Puts every task on the last VM, scored the way the browser would. */
    private ComparisonRequest withCustom() throws Exception {
        ComparisonRequest req = request();
        CustomRun run = new CustomRun();
        run.schedule = new int[40];
        java.util.Arrays.fill(run.schedule, 4);
        run.fitness = LAST_VM_FITNESS;
        run.evaluations = 1;

        CustomAlgorithm c = new CustomAlgorithm();
        c.name = "Last VM";
        c.settings = List.of(setting("a", run, 101, 3), setting("b", run, 101, 3));
        c.testRuns = runs(run, 1, 8);
        req.custom = c;
        return req;
    }

    // The last VM has 3000 of the 10000 MIPS, so the makespan is 10/3 of the reference.
    // With all load on one of 5 VMs every load CV is 2 and Jain fairness is 1/5.
    static final double LAST_VM_FITNESS =
            0.4 * (10000.0 / 3000) + (0.2 + 0.15 + 0.15) * 2 + 0.1 * (1 - 0.2);

    private static CustomSetting setting(String label, CustomRun run, long start, int count) {
        CustomSetting s = new CustomSetting();
        s.label = label;
        s.runs = runs(run, start, count);
        return s;
    }

    private static List<CustomRun> runs(CustomRun run, long start, int count) {
        List<CustomRun> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            CustomRun copy = new CustomRun();
            copy.seed = start + i;
            copy.schedule = run.schedule.clone();
            copy.fitness = run.fitness;
            copy.evaluations = run.evaluations;
            out.add(copy);
        }
        return out;
    }

    @Test
    void ownAlgorithmIsComparedWithTheOthers() throws Exception {
        ComparisonStatus s = finish(start(withCustom()));
        assertEquals("COMPLETE", s.status, s.error);
        ComparisonResult r = s.result;
        assertEquals(4, r.algorithms.size());
        AlgorithmResult mine = r.algorithms.get(3);
        assertEquals("Last VM", mine.name);
        assertEquals(LAST_VM_FITNESS, mine.meanFitness, 1e-9);
        assertEquals(6, r.pairs.size());
        for (PairResult p : r.pairs)
            if (p.b.equals("CUSTOM")) assertEquals("CLEAR", p.verdict);
        assertEquals(20, r.tuning.size());

        // The built-in algorithms are not affected by it.
        ComparisonResult without = finish(start(request())).result;
        for (int i = 0; i < 3; i++)
            assertEquals(without.algorithms.get(i).meanFitness, r.algorithms.get(i).meanFitness);
    }

    @Test
    void ownAlgorithmCannotClaimABetterScore() throws Exception {
        ComparisonRequest req = withCustom();
        req.custom.testRuns.get(0).fitness = 0.1;
        ComparisonStatus s = finish(start(req));
        assertEquals("FAILED", s.status);
        assertTrue(s.error.contains("scored differently"));
    }

    @Test
    void ownAlgorithmMustFollowTheSameRules() throws Exception {
        ComparisonRequest otherSeeds = withCustom();
        otherSeeds.custom.testRuns.get(0).seed = 999;
        expectBadRequest(otherSeeds);

        ComparisonRequest overBudget = withCustom();
        overBudget.custom.testRuns.get(0).evaluations = 501;
        expectBadRequest(overBudget);

        ComparisonRequest doesNotFit = withCustom();
        doesNotFit.custom.testRuns.get(0).schedule[3] = 0;   // needs 4 cores, VM 0 has 2
        expectBadRequest(doesNotFit);

        ComparisonRequest noSuchVm = withCustom();
        noSuchVm.custom.testRuns.get(0).schedule[0] = 5;
        expectBadRequest(noSuchVm);

        ComparisonRequest sameName = withCustom();
        sameName.custom.name = "SHADE";
        expectBadRequest(sameName);
    }

    @Test
    void canBeStopped() throws Exception {
        ComparisonRequest req = request();
        req.workload.maxEvaluations = 200000;
        String id = start(req);
        mvc.perform(delete("/api/v1/comparisons/" + id)).andExpect(status().isNoContent());
        ComparisonStatus s = finish(id);
        assertEquals("STOPPED", s.status);
        assertNull(s.result);
    }

    @Test
    void unfairOrInvalidRequestsAreRejected() throws Exception {
        ComparisonRequest overlap = request();
        overlap.tuningSeedStart = 5;
        expectBadRequest(overlap);

        ComparisonRequest noBudget = request();
        noBudget.workload.maxEvaluations = 0;
        expectBadRequest(noBudget);

        ComparisonRequest tooFew = request();
        tooFew.testSeeds = 2;
        expectBadRequest(tooFew);

        ComparisonRequest impossible = request();
        impossible.workload.tasks.get(0).cpuCores = 64.0;
        expectBadRequest(impossible);

        ComparisonRequest empty = request();
        empty.workload.tasks = List.of();
        expectBadRequest(empty);
    }

    @Test
    void unknownIdIsNotFound() throws Exception {
        mvc.perform(get("/api/v1/comparisons/none")).andExpect(status().isNotFound());
    }
}
