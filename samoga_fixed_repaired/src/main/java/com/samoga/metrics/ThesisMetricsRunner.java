package com.samoga.metrics;

import com.samoga.encoder.DecimalEncoder;
import com.samoga.metrics.evaluators.*;

import java.io.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;

/**
 * ThesisMetricsRunner
 *
 * Computes all 8 thesis metrics for every algorithm and writes
 * one master CSV table ready to paste into your results chapter.
 *
 * Metrics computed:
 *   1. Makespan (s)
 *   2. RAM-CV
 *   2a. BW-CV          ← new
 *   2b. Storage-CV
 *   3. Deadline Violation Rate (%)
 *   4. Jain's Fairness Index (JFI)
 *   5. Composite Fitness Score
 *   6. Rolling Stability Index (RSI)
 *   7. Relative Fitness Degradation % under ±10% noise
 *   8. Peak VM RAM (MB)            ← new
 *   8b. Encoding Memory (decimal vs binary)
 *
 * Usage (call from SamogaRunner or a CloudSim experiment):
 *
 *   ThesisMetricsRunner runner = new ThesisMetricsRunner(
 *       numTasks, numVms, taskMips, taskRamMb, taskStorageMb,
 *       taskBwMbps, taskLength, vmMips, "output/metrics");
 *
 *   runner.addResult("Min-Min",    minMinChromosome);
 *   runner.addResult("SJF",        sjfChromosome);
 *   runner.addResult("Round-Robin",rrChromosome);
 *   runner.addResult("Standard-GA",stdGaChromosome);
 *   runner.addResult("SAMOGA",     samogaEncoder);
 *
 *   runner.exportAll();
 */
public class ThesisMetricsRunner {

    private final int      numTasks;
    private final int      numVms;
    private final double[] taskMips;
    private final double[] taskRamMb;
    private final double[] taskStorageMb;
    private final double[] taskBwMbps;
    private final long[]   taskLength;
    private final double[] vmMips;
    private final String   outputDir;
    private final String   timestamp;

    /** Holds one fully-evaluated row per algorithm */
    private final List<MetricRow> rows = new ArrayList<>();

    // ─────────────────────────────────────────────────────────────────────────

    public ThesisMetricsRunner(int numTasks, int numVms,
                                double[] taskMips, double[] taskRamMb,
                                double[] taskStorageMb, double[] taskBwMbps,
                                long[]   taskLength,  double[] vmMips,
                                String   outputDir) {
        this.numTasks     = numTasks;
        this.numVms       = numVms;
        this.taskMips     = taskMips;
        this.taskRamMb    = taskRamMb;
        this.taskStorageMb= taskStorageMb;
        this.taskBwMbps   = taskBwMbps;
        this.taskLength   = taskLength;
        this.vmMips       = vmMips;
        this.outputDir    = outputDir;
        this.timestamp    = LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        new File(outputDir).mkdirs();
    }

    // ─── Add results (accepts both DecimalEncoder and raw int[]) ─────────────

    /** Add a SAMOGA result (DecimalEncoder). */
    public void addResult(String algorithmName, DecimalEncoder schedule) {
        rows.add(evaluateEncoder(algorithmName, schedule));
    }

    /** Add a baseline result (raw int[] chromosome). */
    public void addResult(String algorithmName, int[] chromosome) {
        rows.add(evaluateChromosome(algorithmName, chromosome));
    }

    // ─── Evaluation ──────────────────────────────────────────────────────────

    private MetricRow evaluateEncoder(String name, DecimalEncoder enc) {
        int[] chrom = enc.getChromosome();
        MetricRow row = buildRow(name, chrom);

        // Encoding memory — DecimalEncoder uses O(N)
        PeakMemoryMetric.EncodingMemoryResult encMem =
                PeakMemoryMetric.computeEncodingMemory(numTasks, numVms);
        row.encodingDecimalKb = encMem.decimalEncodingBytes / 1024.0;
        row.encodingBinaryMb  = encMem.binaryMatrixBytes / (1024.0 * 1024);
        row.encodingReduction = encMem.reductionFactor;

        // RSI (uses CompositeFitnessMetric internally)
        RollingStabilityIndex.RSIResult rsi =
                RollingStabilityIndex.compute(enc, taskMips, taskRamMb, taskStorageMb,
                        taskBwMbps, taskLength, vmMips, numVms);
        row.rsi              = rsi.rsi;
        row.fitnessDegradPct = rsi.relativeDegradationPct;

        System.out.printf("[ThesisMetrics] %-15s → F=%.6f  RSI=%.4f  BW-CV=%.4f  PeakRAM=%.0fMB%n",
                name, row.compositeFitness, row.rsi, row.bwCV, row.peakRamMb);
        return row;
    }

    private MetricRow evaluateChromosome(String name, int[] chrom) {
        MetricRow row = buildRow(name, chrom);

        // Encoding memory — baselines conceptually use O(N×M) binary
        PeakMemoryMetric.EncodingMemoryResult encMem =
                PeakMemoryMetric.computeEncodingMemory(numTasks, numVms);
        row.encodingDecimalKb = encMem.decimalEncodingBytes / 1024.0;  // for reference
        row.encodingBinaryMb  = encMem.binaryMatrixBytes / (1024.0 * 1024);
        row.encodingReduction = encMem.reductionFactor;

        // RSI for baseline
        RollingStabilityIndex.RSIResult rsi =
                RollingStabilityIndex.compute(chrom, taskMips, taskRamMb, taskStorageMb,
                        taskBwMbps, taskLength, vmMips, numVms,
                        RollingStabilityIndex.DEFAULT_NOISE,
                        RollingStabilityIndex.DEFAULT_TRIALS);
        row.rsi              = rsi.rsi;
        row.fitnessDegradPct = rsi.relativeDegradationPct;

        System.out.printf("[ThesisMetrics] %-15s → F=%.6f  RSI=%.4f  BW-CV=%.4f  PeakRAM=%.0fMB%n",
                name, row.compositeFitness, row.rsi, row.bwCV, row.peakRamMb);
        return row;
    }

    /** Shared evaluation that works from a raw int[] chromosome. */
    private MetricRow buildRow(String name, int[] chrom) {
        MetricRow row = new MetricRow();
        row.algorithm = name;

        // 1. Makespan
        row.makespanS = MakespanMetric.compute(chrom, taskLength, vmMips, numVms);

        // 2. CV for all three resources
        ResourceBalanceCVMetric.CVResult cv =
                ResourceBalanceCVMetric.compute(chrom, taskRamMb, taskStorageMb, taskBwMbps, numVms);
        row.ramCV     = cv.ramCV;
        row.storageCV = cv.storageCV;
        row.bwCV      = cv.bandwidthCV;   // Metric 2a — BW-CV
        row.meanCV    = cv.meanCV;

        // 3. Deadline Violation Rate
        DeadlineViolationMetric.DVRResult dvr =
                DeadlineViolationMetric.compute(chrom, taskLength, vmMips, numVms,
                        DeadlineViolationMetric.DEFAULT_MULTIPLIER);
        row.deadlineViolationPct = dvr.violationPct;

        // 4. JFI
        row.jfi = JainFairnessMetric.computeByTaskCount(chrom, numVms);

        // 5. Composite Fitness
        row.compositeFitness = CompositeFitnessMetric.compute(
                chrom, taskRamMb, taskStorageMb, taskBwMbps, taskLength, vmMips, numVms);

        // 8. Peak RAM — Metric 8 (new)
        PeakMemoryMetric.PeakRamResult peakRam =
                PeakMemoryMetric.computePeakRam(chrom, taskRamMb, numVms);
        row.peakRamMb        = peakRam.peakVmRamMb;
        row.meanRamMb        = peakRam.meanVmRamMb;
        row.peakToMeanRamRatio = peakRam.peakToMeanRatio;

        return row;
    }

    // ─── Export ──────────────────────────────────────────────────────────────

    /**
     * Export all metric tables to CSV.
     * Call after all addResult() calls are done.
     */
    public void exportAll() throws IOException {
        exportMasterTable();
        exportEncodingMemoryScale();
        System.out.println("[ThesisMetrics] All CSVs written to: " + outputDir);
    }

    private void exportMasterTable() throws IOException {
        String path = outputDir + "/thesis_metrics_master_" + timestamp + ".csv";
        String[] headers = {
            "algorithm",
            // Gap 1
            "makespan_s", "ram_cv", "bw_cv", "storage_cv", "mean_cv",
            "deadline_violation_pct", "jfi", "composite_fitness",
            // Gap 3
            "peak_vm_ram_mb", "mean_vm_ram_mb", "peak_to_mean_ram_ratio",
            "encoding_decimal_kb", "encoding_binary_mb", "encoding_reduction_x",
            // Gap 4
            "rsi", "fitness_degrad_pct_under_noise",
        };
        try (PrintWriter pw = new PrintWriter(new FileWriter(path))) {
            pw.println(String.join(",", headers));
            for (MetricRow r : rows) {
                pw.printf("%s,%.4f,%.4f,%.4f,%.4f,%.4f,%.2f,%.4f,%.6f," +
                          "%.2f,%.2f,%.4f,%.2f,%.4f,%d,%.4f,%.4f%n",
                    r.algorithm,
                    r.makespanS, r.ramCV, r.bwCV, r.storageCV, r.meanCV,
                    r.deadlineViolationPct, r.jfi, r.compositeFitness,
                    r.peakRamMb, r.meanRamMb, r.peakToMeanRamRatio,
                    r.encodingDecimalKb, r.encodingBinaryMb, r.encodingReduction,
                    r.rsi, r.fitnessDegradPct);
            }
        }
        System.out.println("[ThesisMetrics] Master table → " + path);
    }

    private void exportEncodingMemoryScale() throws IOException {
        String path = outputDir + "/gap3_encoding_memory_" + timestamp + ".csv";
        PeakMemoryMetric.EncodingMemoryResult[] table =
                PeakMemoryMetric.standardScaleTable(numVms);
        try (PrintWriter pw = new PrintWriter(new FileWriter(path))) {
            pw.println("n_tasks,n_vms,decimal_bytes,decimal_human," +
                       "binary_bytes,binary_human,reduction_factor");
            int[] scales = {1_000, 5_000, 10_000, 50_000, 100_000, 400_000};
            for (int i = 0; i < table.length; i++) {
                PeakMemoryMetric.EncodingMemoryResult r = table[i];
                pw.printf("%d,%d,%d,%s,%d,%s,%d%n",
                    scales[i], numVms,
                    r.decimalEncodingBytes, r.decimalHuman,
                    r.binaryMatrixBytes,    r.binaryHuman,
                    r.reductionFactor);
            }
        }
        System.out.println("[ThesisMetrics] Encoding memory scale → " + path);
    }

    // ─── Accessors ────────────────────────────────────────────────────────────

    public List<MetricRow> getRows() { return Collections.unmodifiableList(rows); }

    // ─── Data holder ─────────────────────────────────────────────────────────

    public static class MetricRow {
        public String algorithm;
        // Gap 1
        public double makespanS;
        public double ramCV;
        public double bwCV;          // Metric 2a — BW-CV
        public double storageCV;
        public double meanCV;
        public double deadlineViolationPct;
        public double jfi;
        public double compositeFitness;
        // Gap 3
        public double peakRamMb;     // Metric 8
        public double meanRamMb;
        public double peakToMeanRamRatio;
        public double encodingDecimalKb;
        public double encodingBinaryMb;
        public int    encodingReduction;
        // Gap 4
        public double rsi;
        public double fitnessDegradPct;
    }
}
