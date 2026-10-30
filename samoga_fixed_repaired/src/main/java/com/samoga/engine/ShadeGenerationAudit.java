package com.samoga.engine;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

public final class ShadeGenerationAudit {

    private final int generation;
    private final double sampledCr;
    private final double sampledMr;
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

    public ShadeGenerationAudit(
            int generation,
            double sampledCr,
            double sampledMr,
            ShadeArchive archive) {

        this.generation = generation;
        this.sampledCr = sampledCr;
        this.sampledMr = sampledMr;
        this.crBefore = archive.getCrHistory();
        this.mrBefore = archive.getMrHistory();
        this.commitsBefore = archive.getCommitCount();
    }

    public void recordComparison(
            double parentFitness,
            double offspringFitness) {

        comparisons++;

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
            successfulCr.add(sampledCr);
            successfulMr.add(sampledMr);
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
                generation, sampledCr, sampledMr, comparisons,
                successfulOffspring, invalidComparisons,
                totalImprovement, commitsBefore, commitsAfter,
                Arrays.toString(crBefore), Arrays.toString(mrBefore),
                Arrays.toString(crAfter), Arrays.toString(mrAfter),
                status);
    }
}
