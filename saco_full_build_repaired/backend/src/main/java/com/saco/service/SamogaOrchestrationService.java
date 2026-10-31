package com.saco.service;

import com.saco.model.Models.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * SACO Orchestration Service
 *
 * Wraps the SAMOGA core engine in an async Spring service.
 * Manages a job queue, pushes real-time WebSocket updates,
 * and translates between REST payloads and SAMOGA's internal arrays.
 *
 * Optimization results use the canonical SAMOGA evaluator. Cluster telemetry
 * and Kubernetes placement are separate prototype paths.
 */
@Service
public class SamogaOrchestrationService {

    @Autowired(required = false)
    private SimpMessagingTemplate websocket;

    // Active jobs: jobId → result future
    private final Map<String, CompletableFuture<OptimizeResponse>> jobs
            = new ConcurrentHashMap<>();

    // Live generation counters for status polling
    private final Map<String, AtomicInteger> generationCounters
            = new ConcurrentHashMap<>();

    private final Map<String, Double> bestFitnessTracker
            = new ConcurrentHashMap<>();

    // ─── Public API ──────────────────────────────────────────────────────────

    /**
     * Submit an optimization job asynchronously.
     * Returns a jobId immediately; client polls GET /api/v1/jobs/{id}
     * or listens on WebSocket /topic/jobs/{id}.
     */
    public String submitAsync(OptimizeRequest req) {
        if (req.capacityAware) com.saco.execution.CapacitySupport.eligibility(req);
        String jobId = "job-" + UUID.randomUUID().toString().substring(0, 8);
        generationCounters.put(jobId, new AtomicInteger(0));
        bestFitnessTracker.put(jobId, Double.MAX_VALUE);

        CompletableFuture<OptimizeResponse> future =
                CompletableFuture.supplyAsync(() -> runOptimization(jobId, req));
        jobs.put(jobId, future);
        return jobId;
    }

    /**
     * Run optimization synchronously and return result directly.
     * Only suitable for small workloads (< 1000 tasks).
     */
    public OptimizeResponse runSync(OptimizeRequest req) {
        if (req.capacityAware) com.saco.execution.CapacitySupport.eligibility(req);
        String jobId = "sync-" + UUID.randomUUID().toString().substring(0, 8);
        return runOptimization(jobId, req);
    }

    /**
     * Poll the status of an async job.
     */
    public JobStatus getStatus(String jobId) {
        JobStatus status = new JobStatus();
        status.jobId = jobId;

        CompletableFuture<OptimizeResponse> future = jobs.get(jobId);
        if (future == null) {
            status.status = "NOT_FOUND";
            return status;
        }

        AtomicInteger genCounter = generationCounters.get(jobId);
        status.generation  = genCounter != null ? genCounter.get() : 0;
        status.bestFitness = bestFitnessTracker.getOrDefault(jobId, 1.0);

        if (future.isDone()) {
            status.status      = future.isCompletedExceptionally() ? "FAILED" : "COMPLETE";
            status.progressPct = 100.0;
        } else {
            status.status      = "RUNNING";
            // Approximate progress from generation count
            status.progressPct = Math.min(99.0, status.generation / 5.0);
        }
        return status;
    }

    /**
     * Retrieve the completed result of a job.
     * Returns null if still running or not found.
     */
    public OptimizeResponse getResult(String jobId) {
        CompletableFuture<OptimizeResponse> future = jobs.get(jobId);
        if (future == null || !future.isDone()) return null;
        try {
            return future.get();
        } catch (Exception e) {
            return null;
        }
    }

    // ─── Core optimization logic ─────────────────────────────────────────────

    private OptimizeResponse runOptimization(String jobId, OptimizeRequest req) {
        long startMs = System.currentTimeMillis();

        int n = req.tasks.size();
        int m = req.vms.size();

        // ── Extract resource arrays from payloads ──────────────────────────
        double[] taskMips      = new double[n];
        double[] taskRamMb     = new double[n];
        double[] taskStorageMb = new double[n];
        double[] taskBwMbps    = new double[n];
        long[]   taskLength    = new long[n];

        for (int i = 0; i < n; i++) {
            TaskPayload t  = req.tasks.get(i);
            taskMips[i]    = t.cpuRequest > 1.0 ? t.cpuRequest : t.cpuRequest * 3000.0;
            taskRamMb[i]   = t.ramMb   > 0 ? t.ramMb   : 512.0;
            taskStorageMb[i] = t.storageMb > 0 ? t.storageMb : 1024.0;
            taskBwMbps[i]  = t.bandwidthMbps > 0 ? t.bandwidthMbps : 100.0;
            taskLength[i]  = t.lengthMI > 0 ? t.lengthMI : 1000L;
        }

        double[] vmMips      = new double[m];
        double[] vmRamMb     = new double[m];
        double[] vmStorageMb = new double[m];
        double[] vmBwMbps    = new double[m];

        for (int j = 0; j < m; j++) {
            VmPayload v  = req.vms.get(j);
            vmMips[j]    = v.mips      > 0 ? v.mips      : 2000.0;
            vmRamMb[j]   = v.ramMb     > 0 ? v.ramMb     : 32768.0;
            vmStorageMb[j] = v.storageMb > 0 ? v.storageMb : 1000000.0;
            vmBwMbps[j]  = v.bandwidthMbps > 0 ? v.bandwidthMbps : 10000.0;
        }

        // Optimize with the shared SAMOGA engine and evaluator.
        com.samoga.engine.MultiResourceObjective objective =
            new com.samoga.engine.MultiResourceObjective(n, m)
                .setTaskMips(taskMips).setTaskRamMb(taskRamMb)
                .setTaskStorageMb(taskStorageMb).setTaskBwMbps(taskBwMbps)
                .setTaskLength(taskLength)
                .setVmMips(vmMips).setVmRamMb(vmRamMb)
                .setVmStorageMb(vmStorageMb).setVmBwMbps(vmBwMbps);

        // Apply the requested research objective weights.
        if (req.weights != null) {
            objective.setWeights(
                req.weights.cpu,
                req.weights.ram,
                req.weights.storage,
                req.weights.bandwidth,
                req.weights.fairness
            );
        }

        com.samoga.engine.SamogaEngine.Config config =
            new com.samoga.engine.SamogaEngine.Config();
        config.maxGenerations = req.maxGenerations;
        config.populationSize = req.populationSize;
        config.verbose = false;
        config.seed = req.seed;

        // Use the actual SAMOGA algorithm and evaluation budget.
        config.algorithmMode =
            com.samoga.engine.SamogaEngine.AlgorithmMode.valueOf(
                req.algorithmMode.toUpperCase(java.util.Locale.ROOT)
            );
        config.maxEvaluations = req.maxEvaluations;
        config.fixedCr = req.fixedCr;
        config.fixedMr = req.fixedMr;
        if (req.capacityAware) config.eligibleVms = com.saco.execution.CapacitySupport.eligibility(req);

        com.samoga.engine.SamogaEngine engine =
            new com.samoga.engine.SamogaEngine(n, m, objective, config);
        com.samoga.encoder.DecimalEncoder best = engine.optimize();
        int[] chromosome = best.getChromosome();

        // ── Build response ─────────────────────────────────────────────────
        OptimizeResponse resp = new OptimizeResponse();
        resp.jobId    = jobId;
        resp.status   = "COMPLETE";
        resp.schedule = new ArrayList<>();

        for (int i = 0; i < n; i++) {
            TaskBinding binding = new TaskBinding();
            binding.taskId  = req.tasks.get(i).id != null
                    ? req.tasks.get(i).id : "task-" + i;
            binding.vmId    = req.vms.get(chromosome[i]).id != null
                    ? req.vms.get(chromosome[i]).id : "vm-" + chromosome[i];
            binding.vmIndex = chromosome[i];
            resp.schedule.add(binding);
        }

        resp.metrics = computeMetrics(objective.evaluateDetailed(best));
        resp.rsi = req.measureRsi
                ? objective.stability(best, req.noiseLevel, 30, 2024L).rsi : null;
        if (req.capacityAware) {
            resp.executionRequest = com.saco.execution.CapacitySupport.execution(req, chromosome);
            resp.executionResult = com.saco.execution.CapacityEvaluator.evaluate(resp.executionRequest);
            if (resp.executionResult.rejectedTasks != 0)
                throw new IllegalStateException("Capacity-aware assignment failed final validation");
            resp.durationAssumption = "Fixed duration = task MI / assigned VM MIPS; not a CPU-sharing prediction. Utilization is reserved capacity, not hardware telemetry.";
        }
        resp.runtimeMs = System.currentTimeMillis() - startMs;

        pushComplete(jobId, resp);
        return resp;
    }

    // ─── Simulation (replace with real engine) ────────────────────────────────

    private int[] simulateOptimization(int n, int m,
            double[] taskMips, double[] taskLength, double[] vmMips,
            String jobId, int maxGen) {

        // Start with round-robin
        int[] chrom = new int[n];
        for (int i = 0; i < n; i++) chrom[i] = i % m;

        // Simple greedy improvement simulation
        double[] vmLoad = new double[m];
        for (int i = 0; i < n; i++) vmLoad[chrom[i]] += taskLength[i] / vmMips[chrom[i]];

        int reportInterval = Math.max(1, maxGen / 20);
        for (int gen = 0; gen < maxGen; gen++) {
            // Move heaviest task from most loaded to least loaded VM
            int maxVm = 0, minVm = 0;
            for (int v = 1; v < m; v++) {
                if (vmLoad[v] > vmLoad[maxVm]) maxVm = v;
                if (vmLoad[v] < vmLoad[minVm]) minVm = v;
            }
            // Find best task to move
            double bestGain = 0; int bestTask = -1;
            for (int t = 0; t < n; t++) {
                if (chrom[t] == maxVm) {
                    double gain = taskLength[t]/vmMips[maxVm] - taskLength[t]/vmMips[minVm];
                    if (gain > bestGain) { bestGain = gain; bestTask = t; }
                }
            }
            if (bestTask >= 0 && bestGain > 0) {
                vmLoad[maxVm] -= taskLength[bestTask] / vmMips[maxVm];
                chrom[bestTask] = minVm;
                vmLoad[minVm]  += taskLength[bestTask] / vmMips[minVm];
            }

            double fitness = vmLoad[maxVm];  // approx
            AtomicInteger counter = generationCounters.get(jobId);
            if (counter != null) counter.set(gen);
            bestFitnessTracker.put(jobId, fitness);

            if (gen % reportInterval == 0) {
                pushLiveUpdate(jobId, gen, fitness, 0.5 - gen * 0.001, 0.05);
            }
        }
        return chrom;
    }

    private OptimizeResponse.ObjectiveBreakdown computeMetrics(
            com.samoga.engine.MultiResourceObjective.ObjectiveBreakdown measured) {
        OptimizeResponse.ObjectiveBreakdown bd = new OptimizeResponse.ObjectiveBreakdown();
        bd.makespan = measured.makespanSeconds;
        bd.ramCv = measured.ramImbalance;
        bd.storageCv = measured.storageImbalance;
        bd.bwCv = measured.bwImbalance;
        bd.jfi = 1.0 - measured.fairnessPenalty;
        bd.fairnessPenalty = measured.fairnessPenalty;
        bd.compositeFitness = measured.composite;
        return bd;
    }

    // ─── WebSocket push ───────────────────────────────────────────────────────

    private void pushLiveUpdate(String jobId, int gen, double fitness,
                                 double cr, double mr) {
        if (websocket == null) return;
        LiveUpdate msg = new LiveUpdate();
        msg.type        = "generation";
        msg.jobId       = jobId;
        msg.generation  = gen;
        msg.bestFitness = fitness;
        msg.currentCr   = cr;
        msg.currentMr   = mr;
        websocket.convertAndSend("/topic/jobs/" + jobId, msg);
    }

    private void pushComplete(String jobId, OptimizeResponse resp) {
        if (websocket == null) return;
        LiveUpdate msg = new LiveUpdate();
        msg.type  = "complete";
        msg.jobId = jobId;
        websocket.convertAndSend("/topic/jobs/" + jobId, msg);
    }
}
