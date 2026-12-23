package com.saco;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saco.model.ComparisonModels.*;
import com.saco.model.SensitivityModels.*;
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
class SensitivityApiTest {

    @Autowired MockMvc mvc;
    @Autowired ObjectMapper mapper;

    private static SensitivityRequest request() {
        SensitivityRequest req = new SensitivityRequest();
        req.workload = ComparisonApiTest.request().workload;
        req.seeds = 5;
        return req;
    }

    private String start(String path, Object req) throws Exception {
        String body = mvc.perform(post(path).contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isAccepted())
                .andReturn().getResponse().getContentAsString();
        return mapper.readTree(body).get("id").asText();
    }

    private <T extends JobStatus> T finish(String path, String id, Class<T> type) throws Exception {
        for (int i = 0; i < 600; i++) {
            T s = mapper.readValue(mvc.perform(get(path + "/" + id)).andExpect(status().isOk())
                    .andReturn().getResponse().getContentAsString(), type);
            if (!"RUNNING".equals(s.status)) return s;
            Thread.sleep(50);
        }
        return fail("The study did not finish");
    }

    private SensitivityResult run(SensitivityRequest req) throws Exception {
        SensitivityStatus s = finish("/api/v1/sensitivity",
                start("/api/v1/sensitivity", req), SensitivityStatus.class);
        assertEquals("COMPLETE", s.status, s.error);
        assertEquals(s.totalRuns, s.completedRuns);
        return s.result;
    }

    private void expectBadRequest(SensitivityRequest req) throws Exception {
        mvc.perform(post("/api/v1/sensitivity").contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(req)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").isString());
    }

    @Test
    void ownSettingsGiveTheTuningNumbersOfTheFairComparison() throws Exception {
        SensitivityResult r = run(request());
        ComparisonRequest comparison = ComparisonApiTest.request();
        comparison.tuningSeeds = 5;
        ComparisonResult c = finish("/api/v1/comparisons",
                start("/api/v1/comparisons", comparison), ComparisonStatus.class).result;

        assertEquals(3, r.algorithms.size());
        for (AlgorithmSensitivity a : r.algorithms) {
            List<TuningResult> tuning = c.tuning.stream()
                    .filter(t -> t.algorithm.equals(a.algorithm)).toList();
            assertEquals(6, a.settings.size());
            for (int i = 0; i < 6; i++) {
                assertEquals(tuning.get(i).setting, a.settings.get(i).setting);
                assertEquals(tuning.get(i).meanFitness, a.settings.get(i).meanFitness);
            }
            double best = tuning.stream().mapToDouble(t -> t.meanFitness).min().orElseThrow();
            double worst = tuning.stream().mapToDouble(t -> t.meanFitness).max().orElseThrow();
            assertEquals(worst - best, a.range, 1e-12);
            assertTrue(a.averageLoss >= 0 && a.averageLoss <= a.range);
        }
        assertTrue(r.conclusion.contains("moves least"));
    }

    @Test
    void populationSizeIsTheOnlyChange() throws Exception {
        SensitivityRequest req = request();
        req.change = "POPULATION";
        SensitivityResult r = run(req);
        for (AlgorithmSensitivity a : r.algorithms)
            assertEquals(List.of("population 10", "population 20", "population 40",
                    "population 80", "population 160"), a.settings.stream().map(s -> s.setting).toList());

        // The population size of the workload is replaced, so it must not matter.
        req.workload.populationSize = 77;
        SensitivityResult again = run(req);
        for (int i = 0; i < 3; i++)
            assertEquals(r.algorithms.get(i).range, again.algorithms.get(i).range);
    }

    @Test
    void ownAlgorithmIsIncluded() throws Exception {
        SensitivityRequest req = request();
        req.custom = new CustomAlgorithm();
        req.custom.name = "Last VM";
        req.custom.settings = List.of(custom("a"), custom("b"));
        AlgorithmSensitivity mine = run(req).algorithms.get(3);
        assertEquals("Last VM", mine.name);
        assertEquals(0, mine.range);
        assertEquals(1, mine.pSettings);
        assertFalse(mine.settingsMatter);

        req.custom.settings = List.of(custom("a"));
        expectBadRequest(req);
        req.custom.settings = List.of(custom("a"), custom("b"));
        req.custom.settings.get(1).runs.get(0).seed = 999;
        expectBadRequest(req);
    }

    /** Every task on the last VM, for seeds 101 to 105. */
    private static CustomSetting custom(String label) {
        CustomSetting s = new CustomSetting();
        s.label = label;
        s.runs = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            CustomRun run = new CustomRun();
            run.seed = 101 + i;
            run.schedule = new int[40];
            java.util.Arrays.fill(run.schedule, 4);
            run.fitness = ComparisonApiTest.LAST_VM_FITNESS;
            s.runs.add(run);
        }
        return s;
    }

    @Test
    void canBeStoppedAndUnknownIdsAreNotFound() throws Exception {
        SensitivityRequest req = request();
        req.workload.maxEvaluations = 200000;
        String id = start("/api/v1/sensitivity", req);
        mvc.perform(get("/api/v1/comparisons/" + id)).andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/sensitivity/" + id)).andExpect(status().isNoContent());
        assertEquals("STOPPED", finish("/api/v1/sensitivity", id, SensitivityStatus.class).status);
        mvc.perform(get("/api/v1/sensitivity/none")).andExpect(status().isNotFound());
    }

    @Test
    void invalidRequestsAreRejected() throws Exception {
        SensitivityRequest tooFew = request();
        tooFew.seeds = 4;
        expectBadRequest(tooFew);

        SensitivityRequest unknown = request();
        unknown.change = "OTHER";
        expectBadRequest(unknown);

        SensitivityRequest smallBudget = request();
        smallBudget.change = "POPULATION";
        smallBudget.workload.maxEvaluations = 200;
        expectBadRequest(smallBudget);
    }
}
