package com.saco.model;

import java.util.List;
import java.util.Map;

/**
 * All API data transfer objects for SACO.
 * Kept in one file for clarity — split into separate files for large projects.
 */
public class Models {

    // ─── Inbound: POST /api/v1/optimize ──────────────────────────────────────

    /** A single task/cloudlet submitted for scheduling. */
    public static class TaskPayload {
        public String id;
        public Double cpuCores;
        public double arrivalSeconds;
        public double cpuRequest;      // normalized [0,1] or absolute MIPS
        public double ramMb;
        public double storageMb;
        public double bandwidthMbps;
        public long   lengthMI;        // Million Instructions
        public int    priority;        // 0=low, 500=high
        public int    schedulingClass; // 0-3
    }

    /** A VM/node available for scheduling. */
    public static class VmPayload {
        public String id;
        public Double cpuCores;
        public double mips;
        public double ramMb;
        public double storageMb;
        public double bandwidthMbps;
        public String provider;        // "k8s-node" | "aws-ec2" | "openstack"
        public String zone;
    }

    /** Full optimize request body. */
    public static class OptimizeRequest {
        public List<TaskPayload> tasks;
        public List<VmPayload>   vms;
        public int    maxGenerations = 500;
        public int    populationSize = 100;
        public double noiseLevel     = 0.10;
        public boolean measureRsi    = true;
        public boolean capacityAware = false;
        public Long seed = null; // optional reproducible optimizer run
        public String mode = "async"; // "sync" | "async"

        // Research experiment configuration
        public String algorithmMode = "SHADE";
        public long maxEvaluations = 0;
        public double fixedCr = 0.50;
        public double fixedMr = 0.05;
        public ObjectiveWeights weights = new ObjectiveWeights();
    }

    /** Configurable objective weights; must sum to 1.0. */
    public static class ObjectiveWeights {
        public double cpu = 0.40;
        public double ram = 0.20;
        public double storage = 0.15;
        public double bandwidth = 0.15;
        public double fairness = 0.10;
    }

    // ─── Outbound: optimization results ──────────────────────────────────────

    /** Single task-to-VM binding in the result. */
    public static class TaskBinding {
        public String taskId;
        public String vmId;
        public int    vmIndex;
    }

    /** Full optimize response. */
    public static class OptimizeResponse {
        public String               jobId;
        public String               status;        // RUNNING | COMPLETE | FAILED
        public List<TaskBinding>    schedule;
        public ObjectiveBreakdown   metrics;
        public Double               rsi; // null when measureRsi is false
        public long                 runtimeMs;
        public String               message;
        public com.saco.execution.CapacityEvaluator.Request executionRequest;
        public com.saco.execution.CapacityEvaluator.Result executionResult;
        public String durationAssumption;

        public static class ObjectiveBreakdown {
            public double compositeFitness;
            public double makespan;
            public double ramCv;
            public double storageCv;
            public double bwCv;
            public double fairnessPenalty;
            public double jfi;
        }
    }

    /** Async job status returned immediately on async optimize calls. */
    public static class JobStatus {
        public String jobId;
        public String status;       // QUEUED | RUNNING | COMPLETE | FAILED
        public int    generation;
        public double bestFitness;
        public double progressPct;
        public String eta;
    }

    // ─── Inbound: POST /api/v1/cluster/nodes ─────────────────────────────────

    /** Live node registration from a real cluster. */
    public static class NodeRegistration {
        public String nodeId;
        public String hostname;
        public double totalCpuCores;
        public double totalRamMb;
        public double totalStorageMb;
        public double totalBwMbps;
        public double currentCpuUtil;   // 0–1
        public double currentRamUtil;   // 0–1
        public String provider;
        public String zone;
        public Map<String, String> labels;
    }

    // ─── Outbound: GET /api/v1/cluster/state ─────────────────────────────────

    public static class ClusterState {
        public int    totalNodes;
        public int    totalTasks;
        public double avgCpuUtil;
        public double avgRamUtil;
        public double jfi;
        public double currentMakespan;
        public List<NodeMetrics> nodes;

        public static class NodeMetrics {
            public String nodeId;
            public double cpuUtil;
            public double ramUtil;
            public double storageUtil;
            public double bwUtil;
            public int    taskCount;
        }
    }

    // ─── WebSocket push message ───────────────────────────────────────────────

    public static class LiveUpdate {
        public String type;          // "generation" | "complete" | "cluster_update"
        public String jobId;
        public int    generation;
        public double bestFitness;
        public double currentCr;
        public double currentMr;
        public long   timestamp = System.currentTimeMillis();
    }
}
