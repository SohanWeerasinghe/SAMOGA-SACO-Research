package com.samoga;

import com.samoga.benchmark.CapacityBaselines;
import com.samoga.encoder.DecimalEncoder;
import com.samoga.engine.CapacityModel;
import com.samoga.engine.MultiResourceObjective;
import com.samoga.engine.SamogaEngine;
import com.samoga.metrics.GenerationStats;
import com.samoga.metrics.MetricsExporter;
import com.samoga.noise.StochasticNoiseInjector;
import com.samoga.parser.AlibabaTraceParser;
import com.samoga.parser.GoogleTraceParser;

import java.util.List;
import java.util.Random;

/**
 * Command-line entry point for SAMOGA.
 *
 * Loads or generates a workload, runs {@link SamogaEngine}, evaluates the best
 * schedule with {@link MultiResourceObjective}, measures RSI with
 * {@link StochasticNoiseInjector} and writes the results with
 * {@link MetricsExporter}.
 *
 * <pre>
 *   java -cp samoga-framework-1.0.0.jar com.samoga.SamogaRunner --mode synthetic --tasks 100 --vms 10
 *   java -cp samoga-framework-1.0.0.jar com.samoga.SamogaRunner --mode alibaba --file batch_task.csv --tasks 1000 --vms 10
 * </pre>
 *
 * See the README for all options.
 */
public class SamogaRunner {

    public static void main(String[] args) throws Exception {
        System.out.println("SAMOGA 1.0.0");
        System.out.println();

        // Parse CLI args (simple key=value)
        String mode      = getArg(args, "--mode",  "synthetic");
        String traceFile = getArg(args, "--file",  "");
        int    numTasks  = Integer.parseInt(getArg(args, "--tasks", "5000"));
        int    numVms    = Integer.parseInt(getArg(args, "--vms",   "50"));
        int    maxGen    = Integer.parseInt(getArg(args, "--gen",   "300"));
        int    popSize   = Integer.parseInt(getArg(args, "--pop",   "100"));
        String outputDir = getArg(args, "--output", "output");
        double makespanWeight = Double.parseDouble(
                getArg(args, "--makespan-weight", "0.40"));

        if (!Double.isFinite(makespanWeight)
                || makespanWeight < 0.0
                || makespanWeight > 1.0) {
            throw new IllegalArgumentException(
                    "--makespan-weight must be between 0.0 and 1.0");
        }

        String formula = getArg(args, "--formula", "main")
                .trim().toLowerCase(java.util.Locale.ROOT);
        if (!formula.equals("main") && !formula.equals("proposal"))
            throw new IllegalArgumentException("--formula must be main or proposal");


        String algorithmArg = getArg(args, "--algorithm", "shade")
                .trim().toLowerCase(java.util.Locale.ROOT);

        SamogaEngine.AlgorithmMode algorithmMode;
        switch (algorithmArg) {
            case "shade":
                algorithmMode = SamogaEngine.AlgorithmMode.SHADE;
                break;
            case "fixed":
                algorithmMode = SamogaEngine.AlgorithmMode.FIXED;
                break;
            case "adaptive":
                algorithmMode = SamogaEngine.AlgorithmMode.FITNESS_ADAPTIVE;
                break;
            default:
                throw new IllegalArgumentException(
                        "Unknown algorithm: " + algorithmArg
                        + ". Use shade, fixed, or adaptive.");
        }

        double fixedCr = Double.parseDouble(getArg(args, "--cr", "0.50"));
        double fixedMr = Double.parseDouble(getArg(args, "--mr", "0.05"));
        long evaluationBudget = Long.parseLong(getArg(args, "--budget", "0"));

        System.out.printf("Mode: %s | Tasks: %d | VMs: %d | Gens: %d | Pop: %d%n%n",
                mode, numTasks, numVms, maxGen, popSize);

        // ---- 1. Build workload ----
        double[] taskMips, taskRamMb, taskStorageMb, taskBwMbps;
        double[] taskCores = null;
        long[]   taskLength;

        if ("trace".equals(mode) && !traceFile.isEmpty()) {
            System.out.println("Loading legacy task_events CSV (derived execution-length/bandwidth proxies) from: " + traceFile);
            GoogleTraceParser parser = new GoogleTraceParser();
            List<GoogleTraceParser.TaskSpec> tasks = parser.parseTaskEvents(traceFile, numTasks);
            numTasks     = tasks.size();
            taskMips      = GoogleTraceParser.extractMips(tasks);
            taskRamMb     = GoogleTraceParser.extractRamMb(tasks);
            taskStorageMb = GoogleTraceParser.extractStorageMb(tasks);
            taskBwMbps    = GoogleTraceParser.extractBwMbps(tasks);
            taskLength    = GoogleTraceParser.extractLengthsMI(tasks);
        } else if ("alibaba".equals(mode)) {
            if (traceFile.isEmpty()) {
                throw new IllegalArgumentException(
                        "--mode alibaba requires --file path/to/batch_task.csv");
            }

            long sampleSeed = Long.parseLong(
                    getArg(args, "--sample-seed", "2026"));

            System.out.println("Loading Alibaba 2018 batch tasks from: " + traceFile);
            System.out.println("Alibaba sampling seed: " + sampleSeed);

            AlibabaTraceParser parser = new AlibabaTraceParser();
            String taskCache = getArg(args, "--task-cache", "");
            List<AlibabaTraceParser.TaskSpec> tasks = taskCache.isEmpty()
                    ? parser.parse(java.nio.file.Path.of(traceFile), numTasks, sampleSeed)
                    : parser.parseWithCache(java.nio.file.Path.of(traceFile),
                            numTasks, sampleSeed, java.nio.file.Path.of(taskCache));
            if (!taskCache.isEmpty()) {
                System.out.println("Alibaba sample cache: " + taskCache);
            }

            numTasks = tasks.size();
            taskMips = AlibabaTraceParser.extractMips(tasks);
            taskRamMb = AlibabaTraceParser.extractRamMb(tasks);
            taskStorageMb = AlibabaTraceParser.extractStorageMb(tasks);
            taskBwMbps = AlibabaTraceParser.extractBwMbps(tasks);
            taskLength = AlibabaTraceParser.extractLengthsMI(tasks);
            taskCores = tasks.stream().mapToDouble(t -> t.cpuCores).toArray();

            // Storage/bandwidth are not in the trace. Default: independent seeded
            // log-normal draws (ResourceDemandModel). "proxy" restores the earlier
            // RAM/CPU-derived values for reproducing old experiments.
            String resourceModel = getArg(args, "--resource-model", "lognormal")
                    .trim().toLowerCase(java.util.Locale.ROOT);
            if ("lognormal".equals(resourceModel)) {
                long resourceSeed = Long.parseLong(getArg(args, "--resource-seed", "2026"));
                for (int t = 0; t < numTasks; t++) {
                    long row = tasks.get(t).sourceRow;
                    taskStorageMb[t] = com.samoga.parser.ResourceDemandModel.storageMb(row, resourceSeed);
                    taskBwMbps[t] = com.samoga.parser.ResourceDemandModel.bandwidthMbps(row, resourceSeed);
                }
                System.out.println("Resource model: lognormal | "
                        + com.samoga.parser.ResourceDemandModel.describe(resourceSeed));
            } else if ("proxy".equals(resourceModel)) {
                System.out.println("Resource model: proxy (storage and bandwidth derived from RAM and CPU)");
            } else {
                throw new IllegalArgumentException("--resource-model must be lognormal or proxy");
            }

        } else {
            System.out.println("Using synthetic workload...");
            taskMips      = syntheticMips(numTasks);
            taskRamMb     = syntheticRam(numTasks);
            taskStorageMb = syntheticStorage(numTasks);
            taskBwMbps    = syntheticBandwidth(numTasks);
            taskLength    = syntheticLength(numTasks);
        }

        if (taskCores == null) {
            taskCores = new double[numTasks];
            for (int t = 0; t < numTasks; t++)
                taskCores[t] = taskMips[t] / CapacityModel.MIPS_PER_CORE;
        }

        // VM fleet and capacity constraints.
        // Alibaba mode defaults to the heterogeneous four-resource fleet with
        // capacity enforced. Synthetic/trace modes keep the legacy fleet by
        // default because their generators produce tasks larger than the
        // heterogeneous VM types.
        String defaultProfile = "alibaba".equals(mode) ? "heterogeneous" : "legacy";
        String vmProfile = getArg(args, "--vm-profile", defaultProfile)
                .trim().toLowerCase(java.util.Locale.ROOT);
        CapacityModel.Fleet fleet;
        switch (vmProfile) {
            case "heterogeneous": fleet = CapacityModel.heterogeneousFleet(numVms); break;
            case "legacy":        fleet = CapacityModel.legacyFleet(numVms); break;
            default: throw new IllegalArgumentException(
                    "--vm-profile must be heterogeneous or legacy");
        }
        String capacityArg = getArg(args, "--capacity",
                "heterogeneous".equals(vmProfile) ? "true" : "false");
        if (!capacityArg.equalsIgnoreCase("true") && !capacityArg.equalsIgnoreCase("false"))
            throw new IllegalArgumentException("--capacity must be true or false");
        boolean enforceCapacity = Boolean.parseBoolean(capacityArg);

        double[] vmMips      = fleet.mips;
        double[] vmRamMb     = fleet.ramMb;
        double[] vmStorageMb = fleet.storageMb;
        double[] vmBwMbps    = fleet.bwMbps;

        System.out.println("VM profile: " + vmProfile
                + " | Capacity constraints: " + (enforceCapacity ? "enforced" : "off"));
        System.out.print(fleet.describe());

        boolean[][] eligibleVms = null;
        if (enforceCapacity) {
            eligibleVms = CapacityModel.eligibility(
                    taskCores, taskRamMb, taskStorageMb, taskBwMbps, fleet);
            System.out.println(CapacityModel.summary(
                    taskCores, taskRamMb, taskStorageMb, taskBwMbps, fleet, eligibleVms));
        }

        // ---- 2. Configure objective function ----
        MultiResourceObjective objective = new MultiResourceObjective(numTasks, numVms)
                .setTaskMips(taskMips)
                .setTaskCores(taskCores)
                .setTaskRamMb(taskRamMb)
                .setTaskStorageMb(taskStorageMb)
                .setTaskBwMbps(taskBwMbps)
                .setTaskLength(taskLength)
                .setVmMips(vmMips)
                .setVmCores(fleet.cores)
                .setVmRamMb(vmRamMb)
                .setVmStorageMb(vmStorageMb)
                .setVmBwMbps(vmBwMbps)
                .setCapacityNormalizedBalance("heterogeneous".equals(vmProfile))
                .setWeights(
                        makespanWeight,
                        (1.0 - makespanWeight) * (20.0 / 60.0),
                        (1.0 - makespanWeight) * (15.0 / 60.0),
                        (1.0 - makespanWeight) * (15.0 / 60.0),
                        (1.0 - makespanWeight) * (10.0 / 60.0));
        // The formula in the proposal: makespan and the balance of all four resources.
        if (formula.equals("proposal"))
            objective.setWeights(0.5, 0.125, 0.125, 0.125, 0.125, 0);
        System.out.println("Formula: " + formula);

        String baseline = getArg(args, "--baseline", "");
        if (!baseline.isEmpty()) {
            runBaseline(baseline, taskLength, vmMips, eligibleVms, objective);
            return;
        }

        // ---- 3. Run SAMOGA ----
        SamogaEngine.Config config = new SamogaEngine.Config();
        config.maxGenerations  = maxGen;
        config.populationSize  = popSize;
        config.shadeArchiveSize = Integer.parseInt(getArg(args, "--shade-memory", "10"));
        config.shadeMrSpread = Double.parseDouble(getArg(args, "--shade-mr-spread", "0.1"));
        config.adaptiveMrFactor = Double.parseDouble(getArg(args, "--adaptive-mr-factor", "1.0"));
        config.algorithmMode = algorithmMode;
        config.fixedCr = fixedCr;
        config.fixedMr = fixedMr;
        config.maxEvaluations = evaluationBudget;
        config.eligibleVms = eligibleVms;

        // Ablation switch: --fairness-aging false disables the fairness-aging
        // step (the same for every algorithm) by making the starvation
        // threshold unreachable.
        String fairnessArg = getArg(args, "--fairness-aging", "true");
        if (!fairnessArg.equalsIgnoreCase("true") && !fairnessArg.equalsIgnoreCase("false"))
            throw new IllegalArgumentException("--fairness-aging must be true or false");
        if (!Boolean.parseBoolean(fairnessArg)) {
            config.starvationThreshold = Integer.MAX_VALUE;
        }
        System.out.println("Fairness aging: " + (Boolean.parseBoolean(fairnessArg) ? "on" : "off"));

        // Optional experimental control: retain the default behavior
        // unless convergence stopping is explicitly disabled.
        String disableConvergenceArg =
                getArg(args, "--disable-convergence", "false");

        if (!disableConvergenceArg.equalsIgnoreCase("true")
                && !disableConvergenceArg.equalsIgnoreCase("false")) {
            throw new IllegalArgumentException(
                    "--disable-convergence must be true or false");
        }

        if (Boolean.parseBoolean(disableConvergenceArg)) {
            config.convergenceWindow = maxGen + 1;
        }

        config.verbose         = true;
        String seedArg = getArg(args, "--seed", "");
        config.seed = seedArg.isEmpty() ? null : Long.parseLong(seedArg);

        System.out.printf(
                "Algorithm: %s | Evaluation budget: %s%n",
                algorithmMode,
                evaluationBudget == 0 ? "unlimited"
                        : Long.toString(evaluationBudget));

        if (algorithmMode == SamogaEngine.AlgorithmMode.FIXED) {
            System.out.printf(
                    "Fixed parameters: CR=%.4f | MR=%.4f%n",
                    fixedCr, fixedMr);
        }

        if (algorithmMode == SamogaEngine.AlgorithmMode.SHADE) {
            System.out.printf(java.util.Locale.ROOT,
                    "SHADE parameters: memory=%d | MR spread=%.4f%n",
                    config.shadeArchiveSize, config.shadeMrSpread);
        }
        if (algorithmMode == SamogaEngine.AlgorithmMode.FITNESS_ADAPTIVE) {
            System.out.printf(java.util.Locale.ROOT,
                    "Adaptive parameters: MR range factor=%.4f%n", config.adaptiveMrFactor);
        }

        long startMs = System.currentTimeMillis();
        SamogaEngine engine   = new SamogaEngine(numTasks, numVms, objective, config);
        DecimalEncoder best   = engine.optimize();
        long runtimeMs        = System.currentTimeMillis() - startMs;

        System.out.printf(
                "Objective evaluations used: %d / %s%n",
                engine.getObjectiveEvaluationCount(),
                config.maxEvaluations == 0
                        ? "unlimited"
                        : Long.toString(config.maxEvaluations));

        System.out.printf("%nOptimization complete in %.3fs%n", runtimeMs / 1000.0);

        // ---- 4. Evaluate best schedule ----
        MultiResourceObjective.ObjectiveBreakdown bd = objective.evaluateDetailed(best);
        System.out.println("\nFinal schedule breakdown:");
        System.out.println(bd);
        if (eligibleVms != null) {
            System.out.println("Capacity violations in final schedule: "
                    + CapacityModel.violations(best.getChromosome(), eligibleVms));
        }
        System.out.printf("Fairness-aging candidates: %d evaluated, %d accepted%n",
                engine.getFairnessRescueAttempts(), engine.getFairnessRescuesAccepted());

        // ---- 5. RSI measurement ----
        System.out.println("\nMeasuring schedule stability (±10% noise, 30 trials)...");
        StochasticNoiseInjector injector = new StochasticNoiseInjector(taskMips, 0.10);
        StochasticNoiseInjector.RsiResult rsi =
                injector.computeRollingStabilityIndex(best, objective, 30);
        System.out.println(rsi);

        // ---- 6. Memory footprint report ----
        System.out.printf("%nMemory Report:%n");
        System.out.printf("  Decimal encoding:  %,d bytes (%,d tasks × 4)%n",
                best.memoryBytes(), numTasks);
        System.out.printf("  Binary equivalent: %,d bytes (%,d tasks × %d VMs × 4)%n",
                (long) numTasks * numVms * 4, numTasks, numVms);
        System.out.printf("  Reduction factor:  %.0f×%n", (double) numVms);

        // ---- 7. Export metrics ----
        MetricsExporter exporter = new MetricsExporter(outputDir);
        List<GenerationStats> history = engine.getHistory();

        // Attach RSI to last generation stats
        if (!history.isEmpty()) {
            history.get(history.size() - 1).rollingStabilityIndex = rsi.rsi;
        }

        exporter.exportConvergence(history);

        if (algorithmMode == SamogaEngine.AlgorithmMode.SHADE) {
        java.nio.file.Path auditFile = java.nio.file.Paths.get(
                outputDir, "shade_adaptation_audit.csv");

        try (java.io.BufferedWriter writer =
                     java.nio.file.Files.newBufferedWriter(auditFile)) {
            writer.write(com.samoga.engine.ShadeGenerationAudit.csvHeader());
            writer.newLine();

            for (com.samoga.engine.ShadeGenerationAudit audit
                    : engine.getShadeAuditHistory()) {
                writer.write(audit.toCsv());
                writer.newLine();
            }
        }

        }

        exporter.exportSchedule(best, numVms);
        exporter.exportRsi(rsi);
        exporter.exportSummary(engine.getBestFitness(), bd, rsi, numTasks, numVms, runtimeMs);

        System.out.println("\nAll results exported to: " + outputDir + "/");
        System.out.println("Run 'python scripts/visualize.py " + outputDir + "' to generate plots.");
    }

    /** Build one Round-Robin or Min-Min schedule, print its scores and stop. */
    private static void runBaseline(String name, long[] taskLength, double[] vmMips,
                                    boolean[][] eligibleVms, MultiResourceObjective objective) {
        int[] schedule;
        switch (name) {
            case "rr":     schedule = CapacityBaselines.roundRobin(taskLength.length, vmMips.length, eligibleVms); break;
            case "minmin": schedule = CapacityBaselines.minMin(taskLength, vmMips, eligibleVms); break;
            default: throw new IllegalArgumentException("--baseline must be rr or minmin");
        }
        DecimalEncoder encoded = new DecimalEncoder(taskLength.length, vmMips.length);
        for (int t = 0; t < schedule.length; t++) encoded.forceAssign(t, schedule[t]);
        MultiResourceObjective.ObjectiveBreakdown bd = objective.evaluateDetailed(encoded);
        if (eligibleVms != null) {
            System.out.println("Capacity violations in final schedule: "
                    + CapacityModel.violations(schedule, eligibleVms));
        }
        System.out.printf(java.util.Locale.ROOT,
                "BASELINE,%s,%.8f,%.8f,%.8f,%.8f,%.8f,%.8f,%.8f%n", name,
                bd.composite, bd.makespan, bd.ramImbalance, bd.storageImbalance,
                bd.bwImbalance, bd.fairnessPenalty, bd.cpuImbalance);
    }

    // -------------------------------------------------------------------------
    // Synthetic workload generators
    // -------------------------------------------------------------------------

    /** Heterogeneous MIPS: mix of light (100-500), medium (500-2000), heavy (2000-5000) */
    private static double[] syntheticMips(int n) {
        Random rng = new Random(42);
        double[] mips = new double[n];
        for (int i = 0; i < n; i++) {
            double tier = rng.nextDouble();
            if      (tier < 0.60) mips[i] = 100  + rng.nextDouble() * 400;   // light 60%
            else if (tier < 0.90) mips[i] = 500  + rng.nextDouble() * 1500;  // medium 30%
            else                  mips[i] = 2000 + rng.nextDouble() * 3000;  // heavy 10%
        }
        return mips;
    }

    private static double[] syntheticRam(int n) {
        Random rng = new Random(43);
        double[] ram = new double[n];
        for (int i = 0; i < n; i++) ram[i] = 128 + rng.nextDouble() * 16000;  // 128MB–16GB
        return ram;
    }

    private static double[] syntheticStorage(int n) {
        Random rng = new Random(44);
        double[] s = new double[n];
        for (int i = 0; i < n; i++) s[i] = 500 + rng.nextDouble() * 50000;  // 500MB–50GB
        return s;
    }

    private static double[] syntheticBandwidth(int n) {
        Random rng = new Random(45);
        double[] bw = new double[n];
        for (int i = 0; i < n; i++) bw[i] = 10 + rng.nextDouble() * 990;  // 10–1000 Mbps
        return bw;
    }

    private static long[] syntheticLength(int n) {
        Random rng = new Random(46);
        long[] len = new long[n];
        for (int i = 0; i < n; i++) len[i] = 100 + (long)(rng.nextDouble() * 9900);  // 100–10000 MI
        return len;
    }


    // -------------------------------------------------------------------------
    // CLI argument parser
    // -------------------------------------------------------------------------

    private static String getArg(String[] args, String key, String defaultVal) {
        for (int i = 0; i < args.length - 1; i++) {
            if (args[i].equals(key)) return args[i + 1];
        }
        return defaultVal;
    }
}
