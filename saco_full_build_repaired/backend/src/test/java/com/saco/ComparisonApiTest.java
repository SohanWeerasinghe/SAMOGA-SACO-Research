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

    private static ComparisonRequest request() {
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
