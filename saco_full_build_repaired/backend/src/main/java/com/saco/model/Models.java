package com.saco.model;

import java.util.List;

/**
 * All API data transfer objects for SACO.
 */
public class Models {

    // Inbound: POST /api/v1/optimize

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
        /** Balance the load of every resource relative to each VM's size. */
        public boolean balanceByVmSize = false;
        /** Stop a single run when it no longer improves, before the budget is used up. */
        public boolean earlyStop = true;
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
        public double cpu = 0.40;        // makespan
        public double cpuBalance = 0;    // needs the cores of every task and VM
        public double ram = 0.20;
        public double storage = 0.15;
        public double bandwidth = 0.15;
        public double fairness = 0.10;
    }

    // Outbound: optimization results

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
            public Double cpuCv; // null when the cores of a task or VM are missing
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

    // WebSocket push message

    public static class LiveUpdate {
        public String type;          // "complete"
        public String jobId;
        public int    generation;
        public double bestFitness;
        public double currentCr;
        public double currentMr;
        public long   timestamp = System.currentTimeMillis();
    }
}
