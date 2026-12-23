package com.saco.model;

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
    }

    /** GET /api/v1/comparisons/{id} */
    public static class ComparisonStatus {
        public String id;
        public String status;   // RUNNING | COMPLETE | FAILED | STOPPED
        public String phase;    // Tuning | Testing | Finished
        public int completedRuns;
        public int totalRuns;
        public String error;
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

    public static class Run {
        public long seed;
        public double fitness;
        public double makespan;
    }

    /** A simple rule with no randomness and nothing to tune. */
    public static class BaselineResult {
        public String algorithm;
        public String name;
        public double fitness;
        public double makespan;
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
