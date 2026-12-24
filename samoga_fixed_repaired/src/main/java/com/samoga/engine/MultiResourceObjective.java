package com.samoga.engine;

import com.samoga.encoder.DecimalEncoder;

/** Optimizer facade for the canonical serial-execution evaluator.
 *
 * <p>This objective scores balance; it does not itself reject infeasible
 * schedules. Capacity feasibility (CPU cores, RAM, storage, bandwidth) is
 * enforced by {@link CapacityModel}: the engine only assigns a task to a VM
 * that can hold it ({@code Config.eligibleVms}). When
 * {@link #setCapacityNormalizedBalance(boolean)} is on, the RAM/storage/bandwidth
 * balance terms use load divided by VM capacity (for heterogeneous VMs).
 */
public class MultiResourceObjective {

    // -------------------------------------------------------------------------
    // Weights (must sum to 1.0, configurable per experiment)
    // -------------------------------------------------------------------------
    private double wCpu       = 0.40;  // makespan
    private double wRam       = 0.20;
    private double wStorage   = 0.15;
    private double wBandwidth = 0.15;
    private double wFairness  = 0.10;
    private double wCpuBalance = 0;  // used by the proposal's formula

    // Per-task resource requirements (set by the workload parser)
    private double[] taskMips;       // CPU demand in MIPS
    private double[] taskCores;      // CPU demand in cores (for CPU balance), optional
    private double[] taskRamMb;      // RAM demand in MB
    private double[] taskStorageMb;  // Storage demand in MB
    private double[] taskBwMbps;     // Bandwidth demand in Mbps
    private long[]   taskLength;     // Cloudlet length in MI (for makespan calc)

    // Per-VM capacities
    private double[] vmMips;
    private double[] vmCores;
    private double[] vmRamMb;
    private double[] vmStorageMb;
    private double[] vmBwMbps;

    private final int numVms;
    private final int numTasks;
    private boolean capacityNormalizedBalance = false;

    /**
     * @param numTasks number of tasks / cloudlets
     * @param numVms   number of VMs
     */
    public MultiResourceObjective(int numTasks, int numVms) {
        this.numTasks = numTasks;
        this.numVms   = numVms;
    }

    // -------------------------------------------------------------------------
    // Main evaluation
    // -------------------------------------------------------------------------

    /**
     * Evaluate the fitness of a schedule encoded by {@code enc}.
     * Lower is better.
     *
     * @param enc the decimal-encoded schedule to evaluate
     * @return composite fitness score ≥ 0
     */
    public double evaluate(DecimalEncoder enc) {
        return canonical(enc, null).composite;
    }

    private com.samoga.metrics.evaluators.CompositeFitnessMetric.FitnessBreakdown canonical(
            DecimalEncoder enc, double[] executionScales) {
        if (enc.getNumTasks() != numTasks || enc.getNumVms() != numVms)
            throw new IllegalArgumentException("Schedule dimensions must match objective");
        return com.samoga.metrics.evaluators.CompositeFitnessMetric.computeDetailed(
                enc.getChromosome(), taskRamMb, taskStorageMb, taskBwMbps,
                taskLength, vmMips, numVms, executionScales,
                capacityNormalizedBalance ? vmRamMb : null,
                capacityNormalizedBalance ? vmStorageMb : null,
                capacityNormalizedBalance ? vmBwMbps : null,
                cpuBalance(), wCpu, wRam, wStorage, wBandwidth, wFairness);
    }

    /** Null when the CPU cores are not known. */
    private com.samoga.metrics.evaluators.CompositeFitnessMetric.CpuBalance cpuBalance() {
        if (taskCores == null || vmCores == null) {
            if (wCpuBalance > 0)
                throw new IllegalStateException("CPU balance needs the cores of every task and VM");
            return null;
        }
        return new com.samoga.metrics.evaluators.CompositeFitnessMetric.CpuBalance(
                taskCores, capacityNormalizedBalance ? vmCores : null, wCpuBalance);
    }

    /** Evaluate noisy task durations without changing objective data. */
    public double evaluateWithExecutionScales(DecimalEncoder enc, double[] scales) {
        if (scales == null) throw new IllegalArgumentException("Execution scales required");
        return canonical(enc, scales).composite;
    }

    public com.samoga.metrics.evaluators.RollingStabilityIndex.RSIResult stability(
            DecimalEncoder enc, double noise, int trials, long seed) {
        return com.samoga.metrics.evaluators.RollingStabilityIndex.compute(
                enc.getChromosome(), taskRamMb, taskStorageMb, taskBwMbps,
                taskLength, vmMips, numVms, noise, trials, seed,
                capacityNormalizedBalance ? vmRamMb : null,
                capacityNormalizedBalance ? vmStorageMb : null,
                capacityNormalizedBalance ? vmBwMbps : null,
                cpuBalance(), wCpu, wRam, wStorage, wBandwidth, wFairness);
    }

    // -------------------------------------------------------------------------
    // Decomposed sub-objectives (for dashboard reporting)
    // -------------------------------------------------------------------------

    public static class ObjectiveBreakdown {
        /** Legacy field: normalized makespan, retained for compatibility. */
        public double makespan;
        public double makespanSeconds;
        public double referenceMakespan;
        /** NaN when the CPU cores are not known. */
        public double cpuImbalance = Double.NaN;
        public double ramImbalance;
        public double storageImbalance;
        public double bwImbalance;
        public double fairnessPenalty;
        public double composite;

        @Override
        public String toString() {
            return String.format(
                "Makespan=%.4f  CPU-CV=%.4f  RAM-CV=%.4f  Stor-CV=%.4f  BW-CV=%.4f  Fair=%.4f  → F=%.6f",
                makespan, cpuImbalance, ramImbalance, storageImbalance, bwImbalance, fairnessPenalty, composite);
        }
    }

    /**
     * Evaluate and return a full breakdown of all sub-objective values.
     * Useful for the visualization dashboard.
     */
    public ObjectiveBreakdown evaluateDetailed(DecimalEncoder enc) {
        var measured = canonical(enc, null);
        ObjectiveBreakdown bd = new ObjectiveBreakdown();
        bd.makespan = measured.normMakespan;
        bd.makespanSeconds = measured.makespanSeconds;
        bd.referenceMakespan = measured.referenceMakespan;
        bd.cpuImbalance = measured.cpuCV;
        bd.ramImbalance = measured.ramCV;
        bd.storageImbalance = measured.storageCV;
        bd.bwImbalance = measured.bwCV;
        bd.fairnessPenalty = measured.fairnessPenalty;
        bd.composite = measured.composite;
        return bd;
    }

    // -------------------------------------------------------------------------
    // Setters (called by workload parser)
    // -------------------------------------------------------------------------

    public MultiResourceObjective setTaskMips(double[] v)      { taskMips = v;      return this; }
    public MultiResourceObjective setTaskCores(double[] v)     { taskCores = v;     return this; }
    public MultiResourceObjective setTaskRamMb(double[] v)     { taskRamMb = v;     return this; }
    public MultiResourceObjective setTaskStorageMb(double[] v) { taskStorageMb = v; return this; }
    public MultiResourceObjective setTaskBwMbps(double[] v)    { taskBwMbps = v;    return this; }
    public MultiResourceObjective setTaskLength(long[] v)      { taskLength = v;    return this; }
    public MultiResourceObjective setVmMips(double[] v)        { vmMips = v;        return this; }
    public MultiResourceObjective setVmCores(double[] v)       { vmCores = v;       return this; }
    public MultiResourceObjective setVmRamMb(double[] v)       { vmRamMb = v;       return this; }
    public MultiResourceObjective setVmStorageMb(double[] v)   { vmStorageMb = v;   return this; }
    public MultiResourceObjective setVmBwMbps(double[] v)      { vmBwMbps = v;      return this; }

    /** Balance RAM/storage/bandwidth load relative to each VM's capacity. */
    public MultiResourceObjective setCapacityNormalizedBalance(boolean on) {
        capacityNormalizedBalance = on; return this;
    }

    public boolean isCapacityNormalizedBalance() { return capacityNormalizedBalance; }

    public MultiResourceObjective setWeights(double cpu, double ram,
                                             double storage, double bw, double fair) {
        return setWeights(cpu, 0, ram, storage, bw, fair);
    }

    /** As above, with a weight for CPU balance. {@code makespan} is the first weight above. */
    public MultiResourceObjective setWeights(double makespan, double cpuBalance, double ram,
                                             double storage, double bw, double fair) {
        com.samoga.metrics.evaluators.CompositeFitnessMetric.validateWeights(
                makespan, cpuBalance, ram, storage, bw, fair);
        wCpu = makespan; wCpuBalance = cpuBalance; wRam = ram; wStorage = storage; wBandwidth = bw; wFairness = fair;
        return this;
    }
}
