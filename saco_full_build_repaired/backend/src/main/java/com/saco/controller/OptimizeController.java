package com.saco.controller;

import com.saco.model.Models.*;
import com.saco.service.SamogaOrchestrationService;
import com.saco.service.ClusterStateService;
import com.saco.service.OnlineLimits;
import com.saco.service.TelemetryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

/**
 * SACO REST API Controller
 *
 * Base URL: /api/v1
 *
 * Endpoints:
 *   POST   /api/v1/optimize            - submit optimization job
 *   GET    /api/v1/jobs/{id}           - poll job status
 *   GET    /api/v1/jobs/{id}/result    - retrieve completed result
 *   POST   /api/v1/tasks/batch         - ingest task queue
 *   POST   /api/v1/cluster/nodes       - register live nodes
 *   GET    /api/v1/cluster/state       - current cluster metrics
 *   GET    /api/v1/health              - health check
 *   GET    /api/v1/environment         - algorithm version and kind of computer
 */
@RestController
@RequestMapping("/api/v1")
@CrossOrigin(origins = {"http://localhost:3000", "http://localhost:5173"})
public class OptimizeController {

    @Autowired
    private SamogaOrchestrationService orchestrationService;

    @Autowired
    private ClusterStateService clusterStateService;

    @Autowired
    private TelemetryService telemetryService;

    @Autowired
    private OnlineLimits limits;

    // Health

    @GetMapping("/health")
    public ResponseEntity<Map<String, String>> health() {
        return ResponseEntity.ok(Map.of(
            "status",  "UP",
            "service", "SACO Control Plane",
            "version", "1.0.0",
            "online",  String.valueOf(limits.online())
        ));
    }

    /** What an experiment file records, to explain why a repeated run may differ. */
    @GetMapping("/environment")
    public ResponseEntity<Map<String, String>> environment() {
        return ResponseEntity.ok(EnvironmentInfo.VALUES);
    }

    // Optimization

    /**
     * POST /api/v1/optimize
     *
     * Accepts a full task+VM payload and runs SAMOGA optimization.
     * mode=sync  → waits for result (small workloads only)
     * mode=async → returns jobId immediately, client polls or subscribes via WS
     *
     * Example body:
     * {
     *   "tasks": [{"id":"t1","cpuRequest":0.3,"ramMb":2048,"lengthMI":5000}],
     *   "vms":   [{"id":"vm1","mips":2000,"ramMb":32768}],
     *   "maxGenerations": 500,
     *   "mode": "async"
     * }
     */
    @PostMapping("/optimize")
    public ResponseEntity<?> optimize(@RequestBody OptimizeRequest req) {
        if (req.tasks == null || req.tasks.isEmpty())
            return ResponseEntity.badRequest().body(Map.of("error", "tasks list is empty"));
        if (req.vms == null || req.vms.isEmpty())
            return ResponseEntity.badRequest().body(Map.of("error", "vms list is empty"));

        String validationError = validateResearchRequest(req);
        if (validationError != null)
            return ResponseEntity.badRequest().body(Map.of("error", validationError));

        if ("sync".equalsIgnoreCase(req.mode)) {
            OptimizeResponse result = orchestrationService.runSync(req);
            return ResponseEntity.ok(result);
        } else {
            String jobId = orchestrationService.submitAsync(req);
            return ResponseEntity.accepted().body(Map.of(
                "jobId",   jobId,
                "status",  "QUEUED",
                "wsUrl",   "/topic/jobs/" + jobId,
                "pollUrl", "/api/v1/jobs/" + jobId
            ));
        }
    }

    /**
     * Validate research settings before starting a synchronous or asynchronous job.
     * Prevents invalid experiments from reaching the SAMOGA engine.
     */
    static String validateResearchRequest(OptimizeRequest req) {
        if (req.maxGenerations <= 0)
            return "maxGenerations must be positive";

        if (req.populationSize <= 0)
            return "populationSize must be positive";

        if (req.maxEvaluations < 0)
            return "maxEvaluations cannot be negative";

        if (req.maxEvaluations > 0 &&
                req.maxEvaluations < req.populationSize)
            return "maxEvaluations must be at least populationSize";

        if (req.algorithmMode == null)
            return "algorithmMode is required";

        String algorithm = req.algorithmMode.toUpperCase(Locale.ROOT);

        if (!Set.of("SHADE", "FIXED", "FITNESS_ADAPTIVE").contains(algorithm))
            return "algorithmMode must be SHADE, FIXED or FITNESS_ADAPTIVE";

        if (!Double.isFinite(req.fixedCr) ||
                req.fixedCr < 0 || req.fixedCr > 1)
            return "fixedCr must be between 0 and 1";

        if (!Double.isFinite(req.fixedMr) ||
                req.fixedMr < 0 || req.fixedMr > 1)
            return "fixedMr must be between 0 and 1";

        if (req.weights == null)
            return "weights are required";

        double[] weights = {
            req.weights.cpu,
            req.weights.ram,
            req.weights.storage,
            req.weights.bandwidth,
            req.weights.fairness
        };

        double sum = 0;
        for (double weight : weights) {
            if (!Double.isFinite(weight) || weight < 0 || weight > 1)
                return "Each objective weight must be finite and between 0 and 1";
            sum += weight;
        }

        if (Math.abs(sum - 1.0) > 1e-9)
            return "Objective weights must sum to 1.0";

        return null;
    }

    // Job lifecycle

    /** GET /api/v1/jobs/{id} - poll job status */
    @GetMapping("/jobs/{id}")
    public ResponseEntity<JobStatus> jobStatus(@PathVariable("id") String id) {
        JobStatus status = orchestrationService.getStatus(id);
        if ("NOT_FOUND".equals(status.status))
            return ResponseEntity.notFound().build();
        return ResponseEntity.ok(status);
    }

    /** GET /api/v1/jobs/{id}/result - get completed result */
    @GetMapping("/jobs/{id}/result")
    public ResponseEntity<?> jobResult(@PathVariable("id") String id) {
        String state = orchestrationService.getStatus(id).status;
        if ("NOT_FOUND".equals(state))
            return ResponseEntity.notFound().build();
        if ("FAILED".equals(state))
            return ResponseEntity.internalServerError().body(Map.of(
                "status", "FAILED",
                "error", "Job " + id + " failed and has no result"
            ));
        OptimizeResponse result = orchestrationService.getResult(id);
        if (result == null)
            return ResponseEntity.accepted().body(Map.of(
                "status", "STILL_RUNNING",
                "message", "Job not yet complete. Poll GET /api/v1/jobs/" + id
            ));
        return ResponseEntity.ok(result);
    }

    // Task ingestion

    /**
     * POST /api/v1/tasks/batch
     * Ingests a batch of tasks into the pending queue.
     * Used by Kubernetes webhook or CI/CD pipelines.
     */
    @PostMapping("/tasks/batch")
    public ResponseEntity<Map<String, Object>> ingestTasks(
            @RequestBody List<TaskPayload> tasks) {
        int count = clusterStateService.enqueueTasks(tasks);
        return ResponseEntity.ok(Map.of(
            "queued",  count,
            "message", count + " tasks queued for next optimization cycle"
        ));
    }

    // Cluster management

    /**
     * POST /api/v1/cluster/nodes
     * Register or update a live cluster node.
     * Called by the Prometheus scraper or node agent.
     */
    @PostMapping("/cluster/nodes")
    public ResponseEntity<Map<String, String>> registerNode(
            @RequestBody NodeRegistration node) {
        clusterStateService.registerNode(node);
        return ResponseEntity.ok(Map.of(
            "nodeId", node.nodeId,
            "status", "REGISTERED"
        ));
    }

    /**
     * GET /api/v1/cluster/state
     * Returns current cluster utilization snapshot.
     */
    @GetMapping("/cluster/state")
    public ResponseEntity<ClusterState> clusterState() {
        return ResponseEntity.ok(clusterStateService.getCurrentState());
    }

    /**
     * GET /api/v1/cluster/metrics
     * Returns Prometheus-style metrics for the dashboard.
     */
    @GetMapping("/cluster/metrics")
    public ResponseEntity<Map<String, Object>> clusterMetrics() {
        return ResponseEntity.ok(telemetryService.getLatestMetrics());
    }

    /**
     * POST /api/v1/cluster/optimize-now
     * Triggers an optimization cycle using the current registered
     * nodes as VMs and queued tasks as the workload.
     * This is the main production entry point.
     */
    @PostMapping("/cluster/optimize-now")
    public ResponseEntity<?> optimizeCluster(
            @RequestParam(defaultValue = "500") int generations,
            @RequestParam(defaultValue = "100") int population) {

        OptimizeRequest req = clusterStateService.buildOptimizeRequest();
        if (req == null || req.tasks.isEmpty())
            return ResponseEntity.badRequest().body(Map.of(
                "error", "No tasks in queue. POST tasks to /api/v1/tasks/batch first"
            ));

        req.maxGenerations = generations;
        req.populationSize = population;
        req.mode           = "async";

        String jobId = orchestrationService.submitAsync(req);
        return ResponseEntity.accepted().body(Map.of(
            "jobId",    jobId,
            "tasks",    req.tasks.size(),
            "vms",      req.vms.size(),
            "wsUrl",    "/topic/jobs/" + jobId,
            "pollUrl",  "/api/v1/jobs/" + jobId
        ));
    }
}
