package com.saco.model;

import com.saco.model.ComparisonModels.CustomAlgorithm;
import com.saco.model.ComparisonModels.JobStatus;
import com.saco.model.ComparisonModels.Run;
import com.saco.model.Models.OptimizeRequest;
import java.util.ArrayList;
import java.util.List;

/** Data passed in and out of the sensitivity study. */
public class SensitivityModels {

    /** POST /api/v1/sensitivity */
    public static class SensitivityRequest {
        /** Tasks, VMs, weights, population size and evaluation budget. */
        public OptimizeRequest workload;
        /** OWN: each algorithm's own settings. POPULATION: the population size of every GA. */
        public String change = "OWN";
        public long seedStart = 101;
        public int  seeds = 10;
        /** Optional, OWN only: the user's own algorithm. Only its settings are used. */
        public CustomAlgorithm custom;
    }

    /** GET /api/v1/sensitivity/{id} */
    public static class SensitivityStatus extends JobStatus {
        public SensitivityResult result;
    }

    public static class SensitivityResult {
        public String change;
        public String conclusion;
        public List<String> notes = new ArrayList<>();
        public List<AlgorithmSensitivity> algorithms = new ArrayList<>();
        public int tasks;
        public int vms;
        public int populationSize;
        public long evaluationsPerRun;
        public boolean balanceByVmSize;
        public List<Long> seeds;
        public long runtimeMs;
    }

    public static class AlgorithmSensitivity {
        public String algorithm;
        public String name;
        public List<SettingResult> settings = new ArrayList<>();
        public int best;                // index of the setting with the lowest mean
        public int worst;
        public double range;            // worst mean minus best mean
        public double averageLoss;      // mean of all settings minus best mean
        public double pSettings;        // Friedman test, Holm-corrected
        public boolean settingsMatter;  // pSettings below 0.05
    }

    public static class SettingResult {
        public String setting;
        public double meanFitness;
        public double sdFitness;
        public List<Run> runs = new ArrayList<>();
    }
}
