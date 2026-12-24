package com.samoga.metrics;

/**
 * Snapshot of SAMOGA population statistics for one generation.
 * Written to CSV by {@link MetricsExporter} for Python visualization.
 */
public class GenerationStats {
    public int    generation;
    public double bestFitness;
    public double meanFitness;
    public double worstFitness;
    public double cr;              // crossover rate used this generation
    public double mr;              // mutation rate used this generation
    public double meanArchiveCr;   // SHADE archive mean CR
    public double meanArchiveMr;   // SHADE archive mean MR
    public double makespan;        // seconds
    public double ramImbalance;    // CV
    public double storageImbalance;
    public double bwImbalance;
    public double fairnessPenalty;
    public double cpuImbalance;    // CV, NaN when the CPU cores are not known
    public double rollingStabilityIndex; // RSI - set by noise injector runs

    public static String csvHeader() {
        return "generation,bestFitness,meanFitness,worstFitness," +
               "cr,mr,meanArchiveCr,meanArchiveMr," +
               "makespan,ramImbalance,storageImbalance,bwImbalance," +
               "fairnessPenalty,rollingStabilityIndex,cpuImbalance";
    }

    public String toCsv() {
        return String.format("%d,%.8f,%.8f,%.8f,%.6f,%.6f,%.6f,%.6f," +
                             "%.4f,%.4f,%.4f,%.4f,%.4f,%.6f,%.4f",
                generation, bestFitness, meanFitness, worstFitness,
                cr, mr, meanArchiveCr, meanArchiveMr,
                makespan, ramImbalance, storageImbalance, bwImbalance,
                fairnessPenalty, rollingStabilityIndex, cpuImbalance);
    }
}
