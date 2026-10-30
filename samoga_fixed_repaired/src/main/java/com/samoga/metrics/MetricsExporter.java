package com.samoga.metrics;

import com.samoga.encoder.DecimalEncoder;
import com.samoga.engine.MultiResourceObjective;
import com.samoga.noise.StochasticNoiseInjector;

import java.io.*;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Metrics Exporter — writes SAMOGA experiment results to CSV files
 * for downstream Python visualization (heatmaps, convergence graphs).
 *
 * <p>Produces three files per experiment run:
 * <ol>
 *   <li>{@code convergence_TIMESTAMP.csv} — per-generation fitness and SHADE parameters</li>
 *   <li>{@code schedule_TIMESTAMP.csv}    — final task→VM mapping for heatmap rendering</li>
 *   <li>{@code rsi_TIMESTAMP.csv}         — per-trial fitness under noise injection</li>
 * </ol>
 */
public class MetricsExporter {

    private final String outputDir;
    private final String timestamp;

    public MetricsExporter(String outputDir) {
        this.outputDir = outputDir;
        this.timestamp = LocalDateTime.now()
                .format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        new File(outputDir).mkdirs();
    }

    // -------------------------------------------------------------------------
    // Convergence history
    // -------------------------------------------------------------------------

    /**
     * Write generation-by-generation fitness and SHADE parameter history to CSV.
     *
     * @param history list of {@link GenerationStats} from the engine
     */
    public String exportConvergence(List<GenerationStats> history) throws IOException {
        String path = outputDir + "/convergence_" + timestamp + ".csv";
        try (PrintWriter pw = new PrintWriter(new FileWriter(path))) {
            pw.println(GenerationStats.csvHeader());
            for (GenerationStats s : history) {
                pw.println(s.toCsv());
            }
        }
        System.out.println("[Exporter] Convergence data → " + path);
        return path;
    }

    // -------------------------------------------------------------------------
    // Final schedule (for heatmap)
    // -------------------------------------------------------------------------

    /**
     * Write the final task→VM assignment to CSV.
     * Each row: taskId, vmId, vmLoad (count of tasks on that VM)
     *
     * @param schedule  the best schedule from the engine
     * @param numVms    total VM count
     */
    public String exportSchedule(DecimalEncoder schedule, int numVms) throws IOException {
        String path = outputDir + "/schedule_" + timestamp + ".csv";
        int numTasks = schedule.getNumTasks();
        int[] tasksPerVm = new int[numVms];
        int[] assignment = schedule.getChromosome();
        for (int t : assignment) tasksPerVm[t]++;

        try (PrintWriter pw = new PrintWriter(new FileWriter(path))) {
            pw.println("taskId,vmId,vmTaskCount");
            for (int t = 0; t < numTasks; t++) {
                int vm = assignment[t];
                pw.printf("%d,%d,%d%n", t, vm, tasksPerVm[vm]);
            }
        }
        System.out.println("[Exporter] Schedule data → " + path);
        return path;
    }

    // -------------------------------------------------------------------------
    // RSI trial data
    // -------------------------------------------------------------------------

    /**
     * Write per-trial fitness values from RSI measurement to CSV.
     *
     * @param result the RsiResult from the noise injector
     */
    public String exportRsi(StochasticNoiseInjector.RsiResult result) throws IOException {
        String path = outputDir + "/rsi_" + timestamp + ".csv";
        try (PrintWriter pw = new PrintWriter(new FileWriter(path))) {
            pw.println("trial,fitness");
            for (int i = 0; i < result.trialFitness.length; i++) {
                pw.printf("%d,%.8f%n", i, result.trialFitness[i]);
            }
            pw.printf("# RSI=%.4f mean=%.6f std=%.6f%n",
                    result.rsi, result.meanFitness, result.stdDevFitness);
        }
        System.out.println("[Exporter] RSI data → " + path);
        return path;
    }

    // -------------------------------------------------------------------------
    // Summary report
    // -------------------------------------------------------------------------

    /**
     * Write a human-readable experiment summary to a text file.
     */
    public String exportSummary(double bestFitness,
                                 MultiResourceObjective.ObjectiveBreakdown breakdown,
                                 StochasticNoiseInjector.RsiResult rsi,
                                 int numTasks, int numVms,
                                 long runtimeMs) throws IOException {
        String path = outputDir + "/summary_" + timestamp + ".txt";
        try (PrintWriter pw = new PrintWriter(new FileWriter(path))) {
            pw.println("=== SAMOGA Experiment Summary ===");
            pw.println("Timestamp : " + timestamp);
            pw.printf("Tasks     : %d%n", numTasks);
            pw.printf("VMs       : %d%n", numVms);
            pw.printf("Runtime   : %.2f seconds%n", runtimeMs / 1000.0);
            pw.println();
            pw.println("--- Objective Breakdown ---");
            pw.println(breakdown);
            pw.printf("Best Fitness (composite): %.8f%n", bestFitness);
            pw.println();
            pw.println("--- Stability Under Noise ---");
            pw.println(rsi);
            pw.println(rsi.isRobust() ? "VERDICT: ROBUST schedule" : "VERDICT: UNSTABLE schedule");
        }
        System.out.println("[Exporter] Summary → " + path);
        return path;
    }
}
