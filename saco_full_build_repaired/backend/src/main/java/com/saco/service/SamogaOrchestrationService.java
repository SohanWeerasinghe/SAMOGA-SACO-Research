package com.saco.service;

import com.saco.model.Models.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;

/**
 * SACO Orchestration Service
 *
 * Wraps the SAMOGA core engine in an async Spring service.
 * Manages a job queue, pushes real-time WebSocket updates,
 * and translates between REST payloads and SAMOGA's internal arrays.
 *
 * Optimization results use the canonical SAMOGA evaluator.
 */
@Service
public class SamogaOrchestrationService {

    @Autowired(required = false)
    private SimpMessagingTemplate websocket;

    private static final int KEPT_JOBS = 100;

    @Autowired
    private OnlineLimits limits = new OnlineLimits(false, 0);   // replaced by Spring

    // Active jobs: jobId → result future
    private final Map<String, CompletableFuture<OptimizeResponse>> jobs
            = new ConcurrentHashMap<>();

    // Live generation counters for status polling
    private final Map<String, AtomicInteger> generationCounters
            = new ConcurrentHashMap<>();

    private final Map<String, Double> bestFitnessTracker
            = new ConcurrentHashMap<>();

    // Job ids, oldest first
    private final Queue<String> order = new ArrayDeque<>();

    // Public API

    /**
     * Submit an optimization job asynchronously.
     * Returns a jobId immediately; client polls GET /api/v1/jobs/{id}
     * or listens on WebSocket /topic/jobs/{id}.
     */
    public String submitAsync(OptimizeRequest req) {
        limits.check(req, 1, jobs.values().stream().filter(job -> !job.isDone()).count());
        if (req.capacityAware) com.saco.execution.CapacitySupport.eligibility(req);
        String jobId = "job-" + UUID.randomUUID().toString().substring(0, 8);
        generationCounters.put(jobId, new AtomicInteger(0));
        bestFitnessTracker.put(jobId, Double.MAX_VALUE);

        CompletableFuture<OptimizeResponse> future =
                CompletableFuture.supplyAsync(() -> runOptimization(jobId, req));
        jobs.put(jobId, future);
        forgetOldJobs(jobId);
        return jobId;
    }

    /** Only the last jobs are kept, so a server that runs for weeks does not run out of memory. */
    private synchronized void forgetOldJobs(String newest) {
        order.add(newest);
        while (order.size() > KEPT_JOBS && jobs.get(order.peek()).isDone()) {
            String oldest = order.remove();
            jobs.remove(oldest);
            generationCounters.remove(oldest);
            bestFitnessTracker.remove(oldest);
        }
    }

    /**
     * Run optimization synchronously and return result directly.
     * Only suitable for small workloads (< 1000 tasks).
     */
    public OptimizeResponse runSync(OptimizeRequest req) {
        if (limits.online())
            throw new IllegalArgumentException("Use mode async in the online version");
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

    // Core optimization logic

    /** Task length used by the evaluator; missing lengths count as 1000 MI. */
    static long lengthOf(TaskPayload t) { return t.lengthMI > 0 ? t.lengthMI : 1000L; }

    /** VM speed used by the evaluator; missing speeds count as 2000 MIPS. */
    static double mipsOf(VmPayload v) { return v.mips > 0 ? v.mips : 2000.0; }

    /** Whether CPU balance can be measured: every task and VM gives its cores. */
    public static boolean hasCores(OptimizeRequest req) {
        return req.tasks.stream().allMatch(t -> t.cpuCores != null && t.cpuCores > 0)
                && req.vms.stream().allMatch(v -> v.cpuCores != null && v.cpuCores > 0);
    }

    /** The evaluator for one workload, with the requested objective weights. */
    static com.samoga.engine.MultiResourceObjective buildObjective(OptimizeRequest req) {
        return buildObjective(req, com.samoga.engine.MultiResourceObjective::new);
    }

    /** As above, for an evaluator created by the caller from the task and VM counts. */
    static com.samoga.engine.MultiResourceObjective buildObjective(OptimizeRequest req,
            BiFunction<Integer, Integer, com.samoga.engine.MultiResourceObjective> create) {
        int n = req.tasks.size();
        int m = req.vms.size();

        // Extract resource arrays from payloads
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
            taskLength[i]  = lengthOf(t);
        }

        double[] vmMips      = new double[m];
        double[] vmRamMb     = new double[m];
        double[] vmStorageMb = new double[m];
        double[] vmBwMbps    = new double[m];

        for (int j = 0; j < m; j++) {
            VmPayload v  = req.vms.get(j);
            vmMips[j]    = mipsOf(v);
            vmRamMb[j]   = v.ramMb     > 0 ? v.ramMb     : 32768.0;
            vmStorageMb[j] = v.storageMb > 0 ? v.storageMb : 1000000.0;
            vmBwMbps[j]  = v.bandwidthMbps > 0 ? v.bandwidthMbps : 10000.0;
        }

        com.samoga.engine.MultiResourceObjective objective =
            create.apply(n, m)
                .setTaskMips(taskMips).setTaskRamMb(taskRamMb)
                .setTaskStorageMb(taskStorageMb).setTaskBwMbps(taskBwMbps)
                .setTaskLength(taskLength)
                .setVmMips(vmMips).setVmRamMb(vmRamMb)
                .setVmStorageMb(vmStorageMb).setVmBwMbps(vmBwMbps)
                .setCapacityNormalizedBalance(req.balanceByVmSize);
        if (hasCores(req)) {
            objective.setTaskCores(req.tasks.stream().mapToDouble(t -> t.cpuCores).toArray())
                     .setVmCores(req.vms.stream().mapToDouble(v -> v.cpuCores).toArray());
        }

        // Apply the requested research objective weights.
        if (req.weights != null) {
            objective.setWeights(
                req.weights.cpu,
                req.weights.cpuBalance,
                req.weights.ram,
                req.weights.storage,
                req.weights.bandwidth,
                req.weights.fairness
            );
        }
        return objective;
    }

    private OptimizeResponse runOptimization(String jobId, OptimizeRequest req) {
        long startMs = System.currentTimeMillis();

        int n = req.tasks.size();
        int m = req.vms.size();

        // Optimize with the shared SAMOGA engine and evaluator.
        com.samoga.engine.MultiResourceObjective objective = buildObjective(req);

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
        if (!req.earlyStop) config.convergenceThreshold = 0;
        config.fixedCr = req.fixedCr;
        config.fixedMr = req.fixedMr;
        if (req.capacityAware) config.eligibleVms = com.saco.execution.CapacitySupport.eligibility(req);

        com.samoga.engine.SamogaEngine engine =
            new com.samoga.engine.SamogaEngine(n, m, objective, config);
        com.samoga.encoder.DecimalEncoder best = engine.optimize();
        int[] chromosome = best.getChromosome();

        // Build response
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

    private OptimizeResponse.ObjectiveBreakdown computeMetrics(
            com.samoga.engine.MultiResourceObjective.ObjectiveBreakdown measured) {
        OptimizeResponse.ObjectiveBreakdown bd = new OptimizeResponse.ObjectiveBreakdown();
        bd.makespan = measured.makespanSeconds;
        bd.cpuCv = Double.isNaN(measured.cpuImbalance) ? null : measured.cpuImbalance;
        bd.ramCv = measured.ramImbalance;
        bd.storageCv = measured.storageImbalance;
        bd.bwCv = measured.bwImbalance;
        bd.jfi = 1.0 - measured.fairnessPenalty;
        bd.fairnessPenalty = measured.fairnessPenalty;
        bd.compositeFitness = measured.composite;
        return bd;
    }

    // WebSocket push

    private void pushComplete(String jobId, OptimizeResponse resp) {
        if (websocket == null) return;
        LiveUpdate msg = new LiveUpdate();
        msg.type  = "complete";
        msg.jobId = jobId;
        websocket.convertAndSend("/topic/jobs/" + jobId, msg);
    }
}
