package com.saco;

import com.fasterxml.jackson.databind.JsonNode;
import com.saco.model.ComparisonModels.ComparisonRequest;
import com.saco.model.Models.OptimizeRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** SACO as it runs on a public server, with a small limit: 40 tasks x 500 evaluations x 10 runs. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"saco.online=true", "saco.online.max-work=200000"})
class OnlineVersionTest {

    @Autowired TestRestTemplate rest;

    private static OptimizeRequest workload() {
        OptimizeRequest w = ComparisonApiTest.request().workload;
        w.mode = "async";
        return w;
    }

    private String refusal(String path, Object body) {
        ResponseEntity<JsonNode> answer = rest.postForEntity(path, body, JsonNode.class);
        assertEquals(400, answer.getStatusCode().value());
        return answer.getBody().get("error").asText();
    }

    @Test
    void aSmallRunWorks() throws Exception {
        String id = rest.postForObject("/api/v1/optimize", workload(), JsonNode.class).get("jobId").asText();
        for (int i = 0; i < 100; i++) {
            if ("COMPLETE".equals(rest.getForObject("/api/v1/jobs/" + id, JsonNode.class).get("status").asText())) {
                assertEquals(40, rest.getForObject("/api/v1/jobs/" + id + "/result", JsonNode.class)
                        .get("schedule").size());
                return;
            }
            Thread.sleep(100);
        }
        fail("The run did not finish");
    }

    @Test
    void bigExperimentsAreRefusedWithAReason() {
        ComparisonRequest comparison = ComparisonApiTest.request();   // 18 x 3 + 3 x 8 = 78 runs
        assertTrue(refusal("/api/v1/comparisons", comparison).contains("7.8 times too big"));

        OptimizeRequest endless = workload();
        endless.maxEvaluations = 0;
        endless.maxGenerations = Integer.MAX_VALUE;
        assertTrue(refusal("/api/v1/optimize", endless).contains("times too big"));

        OptimizeRequest crowded = workload();
        crowded.tasks = new ArrayList<>();
        for (int i = 0; i < 26; i++) crowded.tasks.addAll(workload().tasks);
        assertTrue(refusal("/api/v1/optimize", crowded).contains("up to 1000 tasks"));

        OptimizeRequest waiting = workload();
        waiting.mode = "sync";
        assertTrue(refusal("/api/v1/optimize", waiting).contains("async"));
    }

    @Test
    void onlyTheConsoleCanBeReached() {
        for (String path : List.of("/actuator/metrics", "/actuator/health", "/api/v1/cluster/state",
                "/capacity.html", "/ws/info", "/api/v1/health/../cluster/state"))
            assertEquals(404, rest.getForEntity(path, String.class).getStatusCode().value(), path);
        for (String path : List.of("/api/v1/tasks/batch", "/api/v1/cluster/optimize-now", "/scheduler/filter", "/"))
            assertEquals(404, rest.postForEntity(path, List.of(), String.class).getStatusCode().value(), path);
        assertEquals("true", rest.getForObject("/api/v1/health", JsonNode.class).get("online").asText());
        assertEquals(413, rest.exchange("/api/v1/optimize", HttpMethod.POST,
                new org.springframework.http.HttpEntity<>("x".repeat(4_000_001)), String.class)
                .getStatusCode().value());
    }
}
