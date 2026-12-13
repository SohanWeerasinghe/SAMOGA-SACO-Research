package com.samoga.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Per-generation audit of the SHADE memory update.
 *
 * <p>Each offspring samples its own CR and MR, so the audit records the value
 * pair used by every offspring. {@code sampled_cr}/{@code sampled_mr} in the CSV
 * are the means of those per-offspring samples for the generation.
 */
public final class ShadeGenerationAudit {

    private final int generation;
    private double sumSampledCr;
    private double sumSampledMr;
    private final double[] crBefore;
    private final double[] mrBefore;
    private final int commitsBefore;

    private final List<Double> successfulCr = new ArrayList<>();
    private final List<Double> successfulMr = new ArrayList<>();
    private final List<Double> improvements = new ArrayList<>();

    private int comparisons;
    private int successfulOffspring;
    private int invalidComparisons;
    private double totalImprovement;

    private double[] crAfter;
    private double[] mrAfter;
    private int commitsAfter;
    private ShadeMemoryAudit.Status status;

    public ShadeGenerationAudit(int generation, ShadeArchive archive) {

        this.generation = generation;
        this.crBefore = archive.getCrHistory();
        this.mrBefore = archive.getMrHistory();
        this.commitsBefore = archive.getCommitCount();
    }

    /**
     * Record one offspring evaluation together with the CR/MR it was produced with.
     */
    public void recordComparison(
            double cr,
            double mr,
            double parentFitness,
            double offspringFitness) {

        comparisons++;
        sumSampledCr += cr;
        sumSampledMr += mr;

        if (!Double.isFinite(parentFitness)
                || !Double.isFinite(offspringFitness)) {
            invalidComparisons++;
            return;
        }

        if (offspringFitness < parentFitness) {
            double improvement = parentFitness - offspringFitness;

            if (!Double.isFinite(improvement) || improvement <= 0.0) {
                invalidComparisons++;
                return;
            }

            successfulOffspring++;
            totalImprovement += improvement;
            successfulCr.add(cr);
            successfulMr.add(mr);
            improvements.add(improvement);
        }
    }

    public void finish(ShadeArchive archive) {
        crAfter = archive.getCrHistory();
        mrAfter = archive.getMrHistory();
        commitsAfter = archive.getCommitCount();

        status = invalidComparisons > 0
                || !Double.isFinite(totalImprovement)
                ? ShadeMemoryAudit.Status.INSUFFICIENT_EVIDENCE
                : ShadeMemoryAudit.verify(
                        crBefore, mrBefore,
                        crAfter, mrAfter,
                        commitsBefore, commitsAfter,
                        successfulCr, successfulMr, improvements);
    }

    public ShadeMemoryAudit.Status getStatus() {
        return status;
    }

    public int getSuccessfulOffspring() {
        return successfulOffspring;
    }

    public int getComparisons() {
        return comparisons;
    }

    /** Mean CR sampled by this generation's offspring (NaN if none). */
    public double getMeanSampledCr() {
        return comparisons == 0 ? Double.NaN : sumSampledCr / comparisons;
    }

    /** Mean MR sampled by this generation's offspring (NaN if none). */
    public double getMeanSampledMr() {
        return comparisons == 0 ? Double.NaN : sumSampledMr / comparisons;
    }

    /** Distinct successful CR values recorded this generation. */
    public java.util.List<Double> getSuccessfulCr() {
        return java.util.Collections.unmodifiableList(successfulCr);
    }

    public static String csvHeader() {
        return "generation,sampled_cr,sampled_mr,comparisons,"
                + "successful_offspring,invalid_comparisons,"
                + "total_improvement,commits_before,commits_after,"
                + "cr_before,mr_before,cr_after,mr_after,verdict";
    }

    public String toCsv() {
        if (status == null) {
            throw new IllegalStateException("Audit has not been finalized");
        }

        return String.format(Locale.ROOT,
                "%d,%.12g,%.12g,%d,%d,%d,%.12g,%d,%d,\"%s\",\"%s\",\"%s\",\"%s\",%s",
                generation, getMeanSampledCr(), getMeanSampledMr(), comparisons,
                successfulOffspring, invalidComparisons,
                totalImprovement, commitsBefore, commitsAfter,
                Arrays.toString(crBefore), Arrays.toString(mrBefore),
                Arrays.toString(crAfter), Arrays.toString(mrAfter),
                status);
    }
}
