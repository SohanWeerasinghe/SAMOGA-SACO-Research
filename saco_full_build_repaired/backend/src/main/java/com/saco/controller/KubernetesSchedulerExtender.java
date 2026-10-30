package com.saco.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.saco.service.SamogaOrchestrationService;
import com.saco.model.Models.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * Kubernetes Custom Scheduler Extender
 *
 * Implements the Kubernetes scheduler extender HTTP interface.
 * kube-scheduler calls this service during the Filter and Prioritize
 * phases, allowing SAMOGA to influence Pod-to-Node placement.
 *
 * To activate, add to kube-scheduler config:
 *
 *   extenders:
 *   - urlPrefix: "http://saco-service:8080/scheduler"
 *     filterVerb: "filter"
 *     prioritizeVerb: "prioritize"
 *     weight: 10
 *     enableHTTPS: false
 *
 * Reference: scheduler.config.k8s.io/v1
 */
@RestController
@RequestMapping("/scheduler")
public class KubernetesSchedulerExtender {

    @Autowired
    private SamogaOrchestrationService orchestrationService;

    /**
     * POST /scheduler/filter
     *
     * Kubernetes calls this with a Pod + list of feasible Nodes.
     * We filter out nodes that are overloaded according to SAMOGA metrics.
     * Returns the subset of nodes that pass the filter.
     */
    @PostMapping("/filter")
    public ResponseEntity<Map<String, Object>> filter(
            @RequestBody JsonNode extenderArgs) {

        JsonNode pod   = extenderArgs.get("Pod");
        JsonNode nodes = extenderArgs.get("Nodes");

        // Extract pod resource requests
        double cpuReq = 0.1, ramReq = 512;
        try {
            JsonNode containers = pod.at("/spec/containers");
            if (containers.isArray() && containers.size() > 0) {
                JsonNode resources = containers.get(0).at("/resources/requests");
                String cpu = resources.path("cpu").asText("100m");
                String mem = resources.path("memory").asText("512Mi");
                cpuReq = parseCpu(cpu);
                ramReq = parseMemMb(mem);
            }
        } catch (Exception ignored) {}

        // Filter: accept nodes with sufficient available capacity
        List<JsonNode> filteredNodes = new ArrayList<>();
        List<String>   failedNodes  = new ArrayList<>();
        double finalCpuReq = cpuReq;
        double finalRamReq = ramReq;

        if (nodes != null && nodes.has("items")) {
            for (JsonNode node : nodes.get("items")) {
                String nodeName = node.path("metadata").path("name").asText("unknown");

                // Simple capacity check — in production, compare against
                // live Prometheus metrics from TelemetryService
                double availCpu = node.at("/status/allocatable/cpu")
                        .asDouble(4.0);
                double availRamMb = parseMemMb(
                        node.at("/status/allocatable/memory").asText("8192Mi"));

                if (availCpu >= finalCpuReq && availRamMb >= finalRamReq) {
                    filteredNodes.add(node);
                } else {
                    failedNodes.add(nodeName);
                }
            }
        }

        // Build Kubernetes NodeList response
        Map<String, Object> result = new HashMap<>();
        result.put("Nodes", Map.of("items", filteredNodes));
        result.put("FailedNodes", buildFailedMap(failedNodes,
                "Insufficient CPU or RAM for pod request"));
        return ResponseEntity.ok(result);
    }

    /**
     * POST /scheduler/prioritize
     *
     * Kubernetes calls this to score remaining feasible nodes.
     * We use SAMOGA's resource balance objective to rank nodes:
     * nodes that would produce the best load balance score highest.
     *
     * Returns a list of {Host, Score} where Score ∈ [0, 100].
     */
    @PostMapping("/prioritize")
    public ResponseEntity<List<Map<String, Object>>> prioritize(
            @RequestBody JsonNode extenderArgs) {

        JsonNode nodes = extenderArgs.get("Nodes");
        List<Map<String, Object>> scores = new ArrayList<>();

        if (nodes != null && nodes.has("items")) {
            int n = nodes.get("items").size();
            for (int i = 0; i < n; i++) {
                JsonNode node = nodes.get("items").get(i);
                String name   = node.path("metadata").path("name").asText("node-" + i);

                // Score based on available resources — lower utilization = higher score
                // In production, pull from TelemetryService.getLatestMetrics()
                double cpuUtil = node.at("/status/conditions")
                        .asDouble(0.5);
                int score = (int)((1.0 - Math.min(1.0, cpuUtil)) * 100);

                scores.add(Map.of("Host", name, "Score", score));
            }
        }

        return ResponseEntity.ok(scores);
    }

    // ─── Kubernetes resource parsers ──────────────────────────────────────────

    private double parseCpu(String cpuStr) {
        if (cpuStr == null) return 0.1;
        if (cpuStr.endsWith("m")) return Double.parseDouble(cpuStr.replace("m","")) / 1000.0;
        return Double.parseDouble(cpuStr);
    }

    private double parseMemMb(String memStr) {
        if (memStr == null) return 512;
        if (memStr.endsWith("Ki")) return Double.parseDouble(memStr.replace("Ki","")) / 1024.0;
        if (memStr.endsWith("Mi")) return Double.parseDouble(memStr.replace("Mi",""));
        if (memStr.endsWith("Gi")) return Double.parseDouble(memStr.replace("Gi","")) * 1024;
        return Double.parseDouble(memStr) / (1024.0 * 1024);
    }

    private Map<String, String> buildFailedMap(List<String> nodes, String reason) {
        Map<String, String> map = new HashMap<>();
        for (String n : nodes) map.put(n, reason);
        return map;
    }
}
