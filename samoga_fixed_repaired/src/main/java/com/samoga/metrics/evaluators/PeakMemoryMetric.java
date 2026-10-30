package com.samoga.metrics.evaluators;

import com.samoga.encoder.DecimalEncoder;

/**
 * Metric 8 — Peak Memory Usage (MB)
 *
 * Measures the maximum RAM load on any single VM across the schedule.
 * Also measures the ENCODING memory — how much heap the chromosome itself
 * consumes — comparing SAMOGA's O(N) decimal encoder against the traditional
 * O(N×M) binary matrix used in prior literature.
 *
 * Two distinct sub-metrics:
 *
 * (A) Schedule Peak RAM — Max RAM load on any VM (MB)
 *     peakRamMb = max over all VMs v of { sum of taskRam[t] for tasks t on v }
 *
 *     Used to prove Gap 1: a CPU-only scheduler (Min-Min) can stack all
 *     RAM-heavy tasks onto one VM, causing its RAM to exceed physical capacity.
 *     SAMOGA's RAM-CV objective prevents this by penalising imbalance.
 *
 * (B) Encoding Memory — Heap consumed by the chromosome representation (bytes)
 *     Decimal (SAMOGA):  N × 4 bytes          → O(N)
 *     Binary (baselines): N × M × 4 bytes     → O(N × M)
 *
 *     Used to prove Gap 3: at 400,000 tasks × 500 VMs, binary encoding
 *     requires 800 MB for the chromosome alone, before any computation.
 *     SAMOGA's decimal encoder requires only 1.6 MB — a 500× reduction.
 *
 * Why it's in the thesis:
 *   Gap 1: peakRamMb shows a schedule can be CPU-optimal but memory-unsafe.
 *   Gap 3: encodingMemoryBytes shows SAMOGA can scale where baselines cannot.
 *   Both metrics appear in the same table — one row per algorithm and scale.
 *
 * Expected results at 50K tasks, 200 VMs, Google Traces:
 *   Encoding memory (all algorithms using DecimalEncoder): 200 KB
 *   Equivalent binary matrix:                             40 MB
 *   Reduction:                                            200×
 *
 *   Peak RAM per VM (schedule metric — depends on assignment):
 *   Min-Min:      high (stacks RAM-heavy tasks on fast VMs)
 *   SAMOGA:       lower (RAM-CV objective distributes RAM evenly)
 */
public class PeakMemoryMetric {

    // ── (A) Schedule Peak RAM ─────────────────────────────────────────────────

    public static class PeakRamResult {
        /** Max RAM load on any single VM (MB) */
        public final double peakVmRamMb;
        /** VM index carrying the peak load */
        public final int    peakVmIndex;
        /** Mean RAM load across all VMs (MB) */
        public final double meanVmRamMb;
        /** Peak-to-mean ratio: how much worse the busiest VM is vs average */
        public final double peakToMeanRatio;
        /** Total RAM demanded by all tasks (MB) — same for all algorithms */
        public final double totalTaskRamMb;

        public PeakRamResult(double peak, int peakIdx, double mean, double total) {
            this.peakVmRamMb    = peak;
            this.peakVmIndex    = peakIdx;
            this.meanVmRamMb    = mean;
            this.peakToMeanRatio= mean == 0 ? 1.0 : peak / mean;
            this.totalTaskRamMb = total;
        }

        @Override
        public String toString() {
            return String.format(
                "PeakRAM=%.1f MB (VM %d)  Mean=%.1f MB  Peak/Mean=%.2f×  Total=%.1f MB",
                peakVmRamMb, peakVmIndex, meanVmRamMb, peakToMeanRatio, totalTaskRamMb);
        }
    }

    /**
     * Compute peak RAM load across all VMs for a given schedule.
     *
     * @param schedule   task→VM assignment (DecimalEncoder)
     * @param taskRamMb  RAM demand per task in MB
     * @param numVms     number of VMs
     * @return PeakRamResult with peak, mean, and peak-to-mean ratio
     */
    public static PeakRamResult computePeakRam(DecimalEncoder schedule,
                                                double[]        taskRamMb,
                                                int             numVms) {
        double[] vmRamLoad = new double[numVms];
        int numTasks = schedule.getNumTasks();
        double total = 0;

        for (int t = 0; t < numTasks; t++) {
            vmRamLoad[schedule.getVmForTask(t)] += taskRamMb[t];
            total += taskRamMb[t];
        }

        double peak    = 0;
        int    peakIdx = 0;
        double sum     = 0;
        for (int v = 0; v < numVms; v++) {
            sum += vmRamLoad[v];
            if (vmRamLoad[v] > peak) { peak = vmRamLoad[v]; peakIdx = v; }
        }

        return new PeakRamResult(peak, peakIdx, sum / numVms, total);
    }

    /**
     * Compute peak RAM from a raw int[] chromosome (for baselines).
     */
    public static PeakRamResult computePeakRam(int[]    chromosome,
                                                double[] taskRamMb,
                                                int      numVms) {
        double[] vmRamLoad = new double[numVms];
        double total = 0;
        for (int t = 0; t < chromosome.length; t++) {
            vmRamLoad[chromosome[t]] += taskRamMb[t];
            total += taskRamMb[t];
        }
        double peak = 0; int peakIdx = 0; double s = 0;
        for (int v = 0; v < numVms; v++) {
            s += vmRamLoad[v];
            if (vmRamLoad[v] > peak) { peak = vmRamLoad[v]; peakIdx = v; }
        }
        return new PeakRamResult(peak, peakIdx, s / numVms, total);
    }

    // ── (B) Encoding Memory ───────────────────────────────────────────────────

    public static class EncodingMemoryResult {
        /** Heap used by the decimal encoder (bytes): N × 4 */
        public final long decimalEncodingBytes;
        /** Heap used by equivalent binary matrix (bytes): N × M × 4 */
        public final long binaryMatrixBytes;
        /** Reduction factor: binaryMatrixBytes / decimalEncodingBytes = M */
        public final int  reductionFactor;
        /** Human-readable decimal size */
        public final String decimalHuman;
        /** Human-readable binary size */
        public final String binaryHuman;

        public EncodingMemoryResult(int numTasks, int numVms) {
            this.decimalEncodingBytes = (long) numTasks * Integer.BYTES;
            this.binaryMatrixBytes    = (long) numTasks * numVms * Integer.BYTES;
            this.reductionFactor      = numVms;
            this.decimalHuman         = humanReadable(decimalEncodingBytes);
            this.binaryHuman          = humanReadable(binaryMatrixBytes);
        }

        @Override
        public String toString() {
            return String.format(
                "Decimal=%s  Binary=%s  Reduction=%d×",
                decimalHuman, binaryHuman, reductionFactor);
        }
    }

    /**
     * Compute encoding memory footprint for a given problem size.
     *
     * @param numTasks number of tasks / cloudlets (N)
     * @param numVms   number of virtual machines (M)
     * @return EncodingMemoryResult with decimal and binary footprints
     */
    public static EncodingMemoryResult computeEncodingMemory(int numTasks, int numVms) {
        return new EncodingMemoryResult(numTasks, numVms);
    }

    /**
     * Convenience: return a table of encoding memory at standard scales.
     * Use this to generate Gap 3 table rows directly.
     *
     * Scales: 1K, 5K, 10K, 50K, 100K, 400K tasks at 200 VMs.
     */
    public static EncodingMemoryResult[] standardScaleTable(int numVms) {
        int[] scales = {1_000, 5_000, 10_000, 50_000, 100_000, 400_000};
        EncodingMemoryResult[] results = new EncodingMemoryResult[scales.length];
        for (int i = 0; i < scales.length; i++) {
            results[i] = new EncodingMemoryResult(scales[i], numVms);
        }
        return results;
    }

    // ── (C) Runtime heap snapshot ─────────────────────────────────────────────

    /**
     * Capture the JVM's current used heap in MB.
     * Call this BEFORE and AFTER creating a large population to measure
     * the actual heap impact of the encoding in your experiment.
     *
     * Usage:
     *   long before = PeakMemoryMetric.usedHeapMb();
     *   // ... create population ...
     *   long after  = PeakMemoryMetric.usedHeapMb();
     *   long delta  = after - before;  // MB consumed by the population
     */
    public static long usedHeapMb() {
        Runtime rt = Runtime.getRuntime();
        return (rt.totalMemory() - rt.freeMemory()) / (1024 * 1024);
    }

    /**
     * Capture current used heap in bytes (full precision).
     */
    public static long usedHeapBytes() {
        Runtime rt = Runtime.getRuntime();
        return rt.totalMemory() - rt.freeMemory();
    }

    // ── Utility ───────────────────────────────────────────────────────────────

    private static String humanReadable(long bytes) {
        if (bytes < 1024)             return bytes + " B";
        if (bytes < 1024 * 1024)      return String.format("%.1f KB", bytes / 1024.0);
        if (bytes < 1024L * 1024 * 1024) return String.format("%.1f MB", bytes / (1024.0 * 1024));
        return String.format("%.2f GB", bytes / (1024.0 * 1024 * 1024));
    }
}
