package com.samoga.encoder;

import java.util.Arrays;
import java.util.Random;

/**
 * O(N) Decimal Encoder for SAMOGA schedules.
 *
 * <p>Replaces the traditional O(N×M) binary matrix representation with a compact
 * integer array of length N, where each element holds the VM index assigned to
 * that task. Memory usage scales linearly with task count, not with the task×VM
 * product, enabling schedules with 400,000+ tasks to fit in heap.
 *
 * <p>Example (4 tasks, 3 VMs):
 * <pre>
 *   Binary matrix (O(N×M) = 12 cells):     Decimal encoding (O(N) = 4 cells):
 *   Task\VM  VM0  VM1  VM2                   [ 2, 0, 1, 2 ]
 *   Task0     0    0    1   → VM2             T0→VM2, T1→VM0, T2→VM1, T3→VM2
 *   Task1     1    0    0   → VM0
 *   Task2     0    1    0   → VM1
 *   Task3     0    0    1   → VM2
 * </pre>
 *
 * <p>At 400,000 tasks × 500 VMs, binary uses 200M integers; decimal uses 400K.
 * That is a 500× memory reduction.
 */
public class DecimalEncoder {

    private final int numTasks;
    private final int numVms;
    private final int[] chromosome;   // chromosome[taskId] = vmId
    private final Random rng;

    /**
     * @param numTasks number of cloudlets/tasks in the workload
     * @param numVms   number of available virtual machines
     */
    public DecimalEncoder(int numTasks, int numVms) {
        this(numTasks, numVms, new Random());
    }

    /** Caller-supplied random stream for reproducible engine runs. */
    public DecimalEncoder(int numTasks, int numVms, Random rng) {
        if (numTasks <= 0) throw new IllegalArgumentException("numTasks must be > 0");
        if (numVms   <= 0) throw new IllegalArgumentException("numVms must be > 0");
        this.numTasks   = numTasks;
        this.numVms     = numVms;
        this.chromosome = new int[numTasks];
        this.rng        = java.util.Objects.requireNonNull(rng);
    }

    /**
     * Private constructor used by copy() and crossover().
     */
    private DecimalEncoder(int numTasks, int numVms, int[] chromosomeCopy, Random rng) {
        this.numTasks   = numTasks;
        this.numVms     = numVms;
        this.chromosome = chromosomeCopy;
        this.rng        = java.util.Objects.requireNonNull(rng);
    }

    // -------------------------------------------------------------------------
    // Initialization
    // -------------------------------------------------------------------------

    /** Randomize the chromosome: each task is assigned a random VM. */
    public void randomize() {
        for (int i = 0; i < numTasks; i++) {
            chromosome[i] = rng.nextInt(numVms);
        }
    }

    /**
     * Round-robin initialization — good for load-balance starting point.
     * Task i → VM (i % numVms).
     */
    public void initRoundRobin() {
        for (int i = 0; i < numTasks; i++) {
            chromosome[i] = i % numVms;
        }
    }

    // -------------------------------------------------------------------------
    // Genetic Operators
    // -------------------------------------------------------------------------

    /**
     * Uniform crossover between this chromosome and another parent.
     * Each gene is independently taken from either parent with p=0.5.
     *
     * @param other  the second parent
     * @return       a new child chromosome (does not modify either parent)
     */
    public DecimalEncoder uniformCrossover(DecimalEncoder other) {
        if (other.numTasks != this.numTasks || other.numVms != this.numVms) {
            throw new IllegalArgumentException("Parent dimensions must match");
        }
        int[] child = new int[numTasks];
        for (int i = 0; i < numTasks; i++) {
            child[i] = (rng.nextBoolean()) ? this.chromosome[i] : other.chromosome[i];
        }
        return new DecimalEncoder(numTasks, numVms, child, rng);
    }

    /**
     * Two-point crossover between this chromosome and another parent.
     *
     * @param other the second parent
     * @return a new child chromosome
     */
    public DecimalEncoder twoPointCrossover(DecimalEncoder other) {
        int[] child = Arrays.copyOf(this.chromosome, numTasks);
        int p1 = rng.nextInt(numTasks);
        int p2 = rng.nextInt(numTasks);
        if (p1 > p2) { int tmp = p1; p1 = p2; p2 = tmp; }
        for (int i = p1; i <= p2; i++) {
            child[i] = other.chromosome[i];
        }
        return new DecimalEncoder(numTasks, numVms, child, rng);
    }

    /**
     * Mutation: flip each gene to a random VM with probability {@code rate}.
     * Modifies this chromosome in place.
     *
     * @param rate mutation probability per gene (0.0–1.0)
     */
    public void mutate(double rate) {
        for (int i = 0; i < numTasks; i++) {
            if (rng.nextDouble() < rate) {
                chromosome[i] = rng.nextInt(numVms);
            }
        }
    }

    /**
     * Targeted mutation: reassign the given task to a specific VM.
     * Used by the fairness module to rescue starving tasks.
     */
    public void forceAssign(int taskId, int vmId) {
        if (taskId < 0 || taskId >= numTasks) throw new IndexOutOfBoundsException("taskId=" + taskId);
        if (vmId   < 0 || vmId   >= numVms)   throw new IndexOutOfBoundsException("vmId="   + vmId);
        chromosome[taskId] = vmId;
    }

    // -------------------------------------------------------------------------
    // Accessors
    // -------------------------------------------------------------------------

    /** @return VM id assigned to the given task */
    public int getVmForTask(int taskId) {
        return chromosome[taskId];
    }

    /** @return a defensive copy of the full chromosome array */
    public int[] getChromosome() {
        return Arrays.copyOf(chromosome, numTasks);
    }

    public int getNumTasks() { return numTasks; }
    public int getNumVms()   { return numVms;   }

    /** @return a deep copy of this encoder (safe for population management) */
    public DecimalEncoder copy() {
        return new DecimalEncoder(numTasks, numVms, Arrays.copyOf(chromosome, numTasks), rng);
    }

    /**
     * Memory footprint in bytes: 4 bytes per int × numTasks.
     * Compare with binary matrix: 4 × numTasks × numVms bytes.
     */
    public long memoryBytes() {
        return (long) numTasks * Integer.BYTES;
    }

    @Override
    public String toString() {
        if (numTasks <= 20) {
            return "DecimalEncoder" + Arrays.toString(chromosome);
        }
        return String.format("DecimalEncoder[tasks=%d, vms=%d, mem=%dKB]",
                numTasks, numVms, memoryBytes() / 1024);
    }
}
