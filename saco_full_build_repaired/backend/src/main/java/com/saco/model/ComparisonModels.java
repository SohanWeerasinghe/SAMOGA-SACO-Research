package com.saco.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.saco.model.Models.OptimizeRequest;
import java.util.ArrayList;
import java.util.List;

/** Data passed in and out of the fair comparison. */
public class ComparisonModels {

    /** POST /api/v1/comparisons */
    public static class ComparisonRequest {
        /** Tasks, VMs, weights, population size and evaluation budget. */
        public OptimizeRequest workload;
        public long tuningSeedStart = 101;
        public int  tuningSeeds = 10;
        public long testSeedStart = 1;
        public int  testSeeds = 30;
        /** Optional: the user's own algorithm, already run on the same seeds. */
        public CustomAlgorithm custom;
        /** Optional: prices of the VMs, to report cost and to give it a weight. */
        public CostModel cost;
    }

    public static class CostModel {
        /** Share of cost in the fitness, 0 to 1. The workload weights share the rest. */
        public double weight;
        public double[] pricesPerHour;  // dollars, one per VM
    }

    /** Schedules made by the user's script. They are scored again here. */
    public static class CustomAlgorithm {
        public String name;
        public List<CustomSetting> settings;    // 1 to 6, run on the tuning seeds
        public int chosen;                      // index of the best setting
        public List<CustomRun> testRuns;
    }

    public static class CustomSetting {
        public String label;
        public List<CustomRun> runs;
    }

    public static class CustomRun {
        public long seed;
        public int[] schedule;      // VM index of every task
        public double fitness;      // as calculated by the script runner
        public long evaluations;
    }

    /** Progress of a comparison or a sensitivity study. */
    public static class JobStatus {
        public String id;
        public String status;   // RUNNING | COMPLETE | FAILED | STOPPED
        public String phase;    // for example Tuning, Testing or Finished
        public int completedRuns;
        public int totalRuns;
        public String error;
    }

    /** GET /api/v1/comparisons/{id} */
    public static class ComparisonStatus extends JobStatus {
        public ComparisonResult result;
    }

    public static class ComparisonResult {
        public String conclusion;
        public List<String> notes = new ArrayList<>();
        public List<AlgorithmResult> algorithms = new ArrayList<>();
        public List<BaselineResult> baselines = new ArrayList<>();
        public List<PairResult> pairs = new ArrayList<>();
        public List<TuningResult> tuning = new ArrayList<>();
        public int tasks;
        public int vms;
        public int populationSize;
        public long evaluationsPerRun;
        public boolean capacityAware;
        public boolean balanceByVmSize;
        public List<Long> tuningSeeds;
        public List<Long> testSeeds;
        public long runtimeMs;
    }

    /** Test runs of one algorithm with its chosen setting. */
    public static class AlgorithmResult {
        public String algorithm;
        public String name;
        public String setting;
        public double meanFitness;
        public double sdFitness;
        public double minFitness;
        public double maxFitness;
        public double meanMakespan;
        public List<Run> runs = new ArrayList<>();
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Run {
        public long seed;
        public double fitness;
        public double makespan;
        // Only with prices
        public Double cost;             // dollars
        /** Makespan, RAM, storage and bandwidth balance, fairness, cost and CPU balance
         *  (0 when the cores are missing), before weighting. */
        public double[] parts;
    }

    /** A simple rule with no randomness and nothing to tune. */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class BaselineResult {
        public String algorithm;
        public String name;
        public double fitness;
        public double makespan;
        public Double cost;             // as in Run
        public double[] parts;
    }

    /** Two algorithms compared on the same seeds. Lower fitness is better. */
    public static class PairResult {
        public String a;
        public String b;
        public String nameA;
        public String nameB;
        public double meanDifference;   // a minus b
        public int aBetterSeeds;
        public int bBetterSeeds;
        public int ties;
        public double pTTest;           // Holm-corrected
        public double pWilcoxon;        // Holm-corrected
        public String verdict;          // CLEAR | BORDERLINE | NOT_CLEAR
        public String summary;
    }

    /** One setting tried during tuning. */
    public static class TuningResult {
        public String algorithm;
        public String name;
        public String setting;
        public double meanFitness;
        public double sdFitness;
        public boolean chosen;
    }
}
