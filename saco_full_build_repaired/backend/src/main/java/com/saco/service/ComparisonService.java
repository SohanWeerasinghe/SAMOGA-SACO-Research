package com.saco.service;

import com.saco.execution.CapacitySupport;
import com.saco.model.ComparisonModels.*;
import com.saco.model.Models.OptimizeRequest;
import com.saco.model.Models.TaskPayload;
import com.saco.model.Models.VmPayload;
import com.saco.service.JobQueue.Job;
import com.samoga.benchmark.CapacityBaselines;
import com.samoga.encoder.DecimalEncoder;
import com.samoga.engine.MultiResourceObjective;
import com.samoga.engine.SamogaEngine;
import com.samoga.engine.SamogaEngine.AlgorithmMode;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.function.Consumer;
import java.util.stream.LongStream;

/**
 * Fair comparison of the three GA modes, and optionally the user's own
 * algorithm, on one workload.
 *
 * 1. Tuning: every algorithm gets the same number of settings, tried on the same
 *    tuning seeds. The setting with the lowest mean fitness is chosen.
 * 2. Test: the chosen settings run on a separate set of seeds, shared by all.
 * 3. Statistics: paired t-test and Wilcoxon test per pair, Holm-corrected.
 *
 * Every run uses exactly the same number of evaluations. The settings are the
 * ones in samoga_fixed_repaired/scripts/run_tuned_comparison.py.
 */
@Service
public class ComparisonService {

    private static final double SIGNIFICANCE = 0.05;
    static final int MAX_SETTINGS = 6;
    static final String CUSTOM = "CUSTOM";

    /** One value of an algorithm's own parameters. */
    record Setting(String label, Consumer<SamogaEngine.Config> apply) { }

    record Algorithm(String key, String name, AlgorithmMode mode, List<Setting> settings) { }

    static final List<Algorithm> ALGORITHMS = List.of(
        new Algorithm("SHADE", "SHADE", AlgorithmMode.SHADE, shadeSettings()),
        new Algorithm("FIXED", "Fixed GA", AlgorithmMode.FIXED, fixedSettings()),
        new Algorithm("FITNESS_ADAPTIVE", "Fitness-adaptive GA",
                AlgorithmMode.FITNESS_ADAPTIVE, adaptiveSettings()));

    private static List<Setting> shadeSettings() {
        List<Setting> out = new ArrayList<>();
        for (int memory : new int[] {10, 20})
            for (double spread : new double[] {0.01, 0.03, 0.1})
                out.add(new Setting("memory " + memory + ", mutation spread " + spread, c -> {
                    c.shadeArchiveSize = memory;
                    c.shadeMrSpread = spread;
                }));
        return out;
    }

    private static List<Setting> fixedSettings() {
        List<Setting> out = new ArrayList<>();
        for (double rate : new double[] {0.001, 0.002, 0.005, 0.01, 0.02, 0.05})
            out.add(new Setting("mutation rate " + rate, c -> c.fixedMr = rate));
        return out;
    }

    private static List<Setting> adaptiveSettings() {
        List<Setting> out = new ArrayList<>();
        for (double factor : new double[] {0.05, 0.1, 0.2, 0.5, 1.0, 2.0})
            out.add(new Setting("mutation range x " + factor, c -> c.adaptiveMrFactor = factor));
        return out;
    }

    private final JobQueue jobs;
    private final OnlineLimits limits;

    public ComparisonService(JobQueue jobs, OnlineLimits limits) {
        this.jobs = jobs;
        this.limits = limits;
    }

    // Public API

    public String submit(ComparisonRequest req) {
        validate(req);
        boolean[][] eligible = req.workload.capacityAware
                ? CapacitySupport.eligibility(req.workload) : null;
        if (req.custom != null) validateCustom(req, eligible);
        int settings = ALGORITHMS.stream().mapToInt(a -> a.settings().size()).sum();
        int runs = settings * req.tuningSeeds + ALGORITHMS.size() * req.testSeeds;
        limits.check(req.workload, runs, jobs.running());
        return jobs.submit(ComparisonResult.class, runs,
                job -> compare(req, eligible, job));
    }

    /** Null when the id is unknown. */
    public ComparisonStatus status(String id) {
        Job<ComparisonResult> job = jobs.find(id, ComparisonResult.class);
        if (job == null) return null;
        ComparisonStatus out = new ComparisonStatus();
        out.result = job.report(out);
        return out;
    }

    public boolean stop(String id) {
        return jobs.stop(id, ComparisonResult.class);
    }

    static void validateBudget(OptimizeRequest w) {
        if (w.maxEvaluations <= 0)
            throw new IllegalArgumentException(
                    "A positive maxEvaluations is required so that every run gets the same budget");
        if (w.populationSize < 2)
            throw new IllegalArgumentException("populationSize must be at least 2");
    }

    private static void validate(ComparisonRequest req) {
        validateBudget(req.workload);
        if (req.tuningSeeds < 2 || req.tuningSeeds > 30)
            throw new IllegalArgumentException("tuningSeeds must be between 2 and 30");
        if (req.testSeeds < 5 || req.testSeeds > 60)
            throw new IllegalArgumentException("testSeeds must be between 5 and 60");
        if (req.tuningSeedStart < 0 || req.testSeedStart < 0)
            throw new IllegalArgumentException("Seeds cannot be negative");
        PricedObjective.validate(req.cost, req.workload.vms.size());
        if (req.cost != null && req.custom != null)
            throw new IllegalArgumentException("Your own algorithm cannot take part in a comparison with prices");
        if (req.tuningSeedStart < req.testSeedStart + req.testSeeds
                && req.testSeedStart < req.tuningSeedStart + req.tuningSeeds)
            throw new IllegalArgumentException("Tuning seeds and test seeds must not overlap");
    }

    private static void validateCustom(ComparisonRequest req, boolean[][] eligible) {
        CustomAlgorithm c = req.custom;
        validateCustomSettings(req.workload, eligible, c, seeds(req.tuningSeedStart, req.tuningSeeds));
        if (c.chosen < 0 || c.chosen >= c.settings.size())
            throw new IllegalArgumentException("The chosen setting does not exist");
        validateRuns(req.workload, eligible, c.name, c.testRuns, seeds(req.testSeedStart, req.testSeeds));
    }

    static void validateCustomSettings(OptimizeRequest w, boolean[][] eligible,
                                       CustomAlgorithm c, List<Long> seeds) {
        if (c.name == null || c.name.isBlank() || c.name.length() > 60)
            throw new IllegalArgumentException("Your algorithm needs a name of up to 60 characters");
        if (ALGORITHMS.stream().anyMatch(a -> a.name().equalsIgnoreCase(c.name.trim())))
            throw new IllegalArgumentException("Give your algorithm a name of its own, not " + c.name);
        if (c.settings == null || c.settings.isEmpty() || c.settings.size() > MAX_SETTINGS)
            throw new IllegalArgumentException("Your algorithm needs 1 to " + MAX_SETTINGS + " settings");
        for (CustomSetting s : c.settings) validateRuns(w, eligible, c.name, s.runs, seeds);
    }

    private static void validateRuns(OptimizeRequest w, boolean[][] eligible, String name,
                                     List<CustomRun> runs, List<Long> seeds) {
        if (runs == null || !runs.stream().map(r -> r.seed).toList().equals(seeds))
            throw new IllegalArgumentException(name + " was not run on the same seeds as the others");
        int tasks = w.tasks.size(), vms = w.vms.size();
        for (CustomRun run : runs) {
            if (run.schedule == null || run.schedule.length != tasks)
                throw new IllegalArgumentException(name + " did not place every task");
            for (int vm : run.schedule)
                if (vm < 0 || vm >= vms)
                    throw new IllegalArgumentException(name + " used a VM that does not exist");
            if (run.evaluations < 0 || run.evaluations > w.maxEvaluations)
                throw new IllegalArgumentException(name + " used more evaluations than allowed");
            checkCapacity(run.schedule, eligible, name);
        }
    }

    // Comparison

    private ComparisonResult compare(ComparisonRequest req, boolean[][] eligible,
                                     Job<ComparisonResult> job)
            throws Exception {
        long start = System.currentTimeMillis();
        OptimizeRequest w = req.workload;
        List<Long> tuningSeeds = seeds(req.tuningSeedStart, req.tuningSeeds);
        List<Long> testSeeds = seeds(req.testSeedStart, req.testSeeds);

        ComparisonResult result = new ComparisonResult();
        result.tasks = w.tasks.size();
        result.vms = w.vms.size();
        result.populationSize = w.populationSize;
        result.evaluationsPerRun = w.maxEvaluations;
        result.capacityAware = w.capacityAware;
        result.balanceByVmSize = w.balanceByVmSize;
        result.tuningSeeds = tuningSeeds;
        result.testSeeds = testSeeds;

        // Tuning
        job.phase = "Tuning";
        Map<Algorithm, Setting> chosen = new LinkedHashMap<>();
        Map<Setting, List<Future<Run>>> tuningRuns = new LinkedHashMap<>();
        for (Algorithm a : ALGORITHMS)
            for (Setting s : a.settings())
                tuningRuns.put(s, startRuns(jobs, job, w, eligible, req.cost, a, s, tuningSeeds));
        for (Algorithm a : ALGORITHMS) {
            TuningResult best = null;
            for (Setting s : a.settings()) {
                TuningResult row = tuningRow(a.key(), a.name(), s.label(),
                        collect(tuningRuns.get(s)));
                result.tuning.add(row);
                if (best == null || row.meanFitness < best.meanFitness) {
                    best = row;
                    chosen.put(a, s);
                }
            }
            best.chosen = true;
        }
        if (req.custom != null) addCustomTuning(w, req.custom, result);

        // Test
        job.phase = "Testing";
        Map<Algorithm, List<Future<Run>>> testRuns = new LinkedHashMap<>();
        for (Algorithm a : ALGORITHMS)
            testRuns.put(a, startRuns(jobs, job, w, eligible, req.cost, a, chosen.get(a), testSeeds));
        for (Algorithm a : ALGORITHMS) {
            result.algorithms.add(summarize(a.key(), a.name(), chosen.get(a).label(),
                    collect(testRuns.get(a))));
        }
        if (req.custom != null) result.algorithms.add(customResult(w, req.custom));

        addBaselines(w, eligible, req.cost, result);
        result.pairs = comparePairs(result.algorithms);
        result.conclusion = conclusion(result.algorithms, result.pairs);
        addNotes(result);
        if (req.custom != null) addCustomNotes(req, result);
        result.runtimeMs = System.currentTimeMillis() - start;
        return result;
    }

    private static AlgorithmResult summarize(String key, String name, String setting, List<Run> runs) {
        double[] fitness = fitness(runs);
        AlgorithmResult row = new AlgorithmResult();
        row.algorithm = key;
        row.name = name;
        row.setting = setting;
        row.runs = runs;
        row.meanFitness = PairedTests.mean(fitness);
        row.sdFitness = PairedTests.sd(fitness);
        row.minFitness = Arrays.stream(fitness).min().orElseThrow();
        row.maxFitness = Arrays.stream(fitness).max().orElseThrow();
        row.meanMakespan = runs.stream().mapToDouble(r -> r.makespan).average().orElseThrow();
        return row;
    }

    private static TuningResult tuningRow(String key, String name, String setting, List<Run> runs) {
        double[] fitness = fitness(runs);
        TuningResult row = new TuningResult();
        row.algorithm = key;
        row.name = name;
        row.setting = setting;
        row.meanFitness = PairedTests.mean(fitness);
        row.sdFitness = PairedTests.sd(fitness);
        return row;
    }

    // The user's own algorithm

    private static void addCustomTuning(OptimizeRequest w, CustomAlgorithm c, ComparisonResult result) {
        List<TuningResult> rows = c.settings.stream()
                .map(s -> tuningRow(CUSTOM, c.name, s.label, score(w, c.name, s.runs))).toList();
        TuningResult chosen = rows.get(c.chosen);
        if (rows.stream().anyMatch(r -> r.meanFitness < chosen.meanFitness - 1e-9))
            throw new IllegalStateException(c.name + " was not tested with its best setting");
        chosen.chosen = true;
        result.tuning.addAll(rows);
    }

    private static AlgorithmResult customResult(OptimizeRequest w, CustomAlgorithm c) {
        return summarize(CUSTOM, c.name, c.settings.get(c.chosen).label, score(w, c.name, c.testRuns));
    }

    /** Scores the schedules here, so every algorithm is judged by the same code. */
    static List<Run> score(OptimizeRequest w, String name, List<CustomRun> runs) {
        MultiResourceObjective objective = SamogaOrchestrationService.buildObjective(w);
        List<Run> out = new ArrayList<>();
        for (CustomRun r : runs) {
            var measured = objective.evaluateDetailed(encode(r.schedule, w.vms.size()));
            if (!(Math.abs(measured.composite - r.fitness) <= 1e-9))
                throw new IllegalStateException(name + " was scored differently in the browser and here");
            Run run = new Run();
            run.seed = r.seed;
            run.fitness = measured.composite;
            run.makespan = measured.makespanSeconds;
            out.add(run);
        }
        return out;
    }

    static List<Long> seeds(long start, int count) {
        return LongStream.range(start, start + count).boxed().toList();
    }

    static double[] fitness(List<Run> runs) {
        return runs.stream().mapToDouble(r -> r.fitness).toArray();
    }

    static List<Future<Run>> startRuns(JobQueue jobs, Job<?> job, OptimizeRequest w,
                                       boolean[][] eligible, CostModel cost,
                                       Algorithm a, Setting s, List<Long> seeds) {
        List<Future<Run>> out = new ArrayList<>();
        for (long seed : seeds) out.add(jobs.startRun(job, () -> runOnce(w, eligible, cost, a, s, seed)));
        return out;
    }

    static List<Run> collect(List<Future<Run>> runs) throws Exception {
        List<Run> out = new ArrayList<>();
        try {
            for (Future<Run> run : runs) out.add(run.get());
        } catch (ExecutionException e) {
            if (e.getCause() instanceof Exception cause) throw cause;
            throw e;
        }
        return out;
    }

    private static Run runOnce(OptimizeRequest w, boolean[][] eligible, CostModel cost,
                               Algorithm a, Setting s, long seed) {
        SamogaEngine.Config config = new SamogaEngine.Config();
        config.algorithmMode = a.mode();
        config.populationSize = w.populationSize;
        config.maxEvaluations = w.maxEvaluations;
        config.fixedCr = w.fixedCr;
        config.eligibleVms = eligible;
        config.seed = seed;
        config.verbose = false;
        // Only the evaluation budget may end a run, never the generation limit
        // or early convergence. Every generation uses at least one evaluation.
        config.maxGenerations = (int) Math.min(Integer.MAX_VALUE, w.maxEvaluations);
        config.convergenceThreshold = 0;
        s.apply().accept(config);

        PricedObjective objective = PricedObjective.of(w, eligible, cost);
        SamogaEngine engine = new SamogaEngine(w.tasks.size(), w.vms.size(), objective, config);
        DecimalEncoder best = engine.optimize();

        if (engine.getObjectiveEvaluationCount() != w.maxEvaluations)
            throw new IllegalStateException(a.name() + " used "
                    + engine.getObjectiveEvaluationCount() + " evaluations instead of "
                    + w.maxEvaluations);
        checkCapacity(best.getChromosome(), eligible, a.name());

        MultiResourceObjective.ObjectiveBreakdown measured = objective.evaluateDetailed(best);
        Run run = new Run();
        run.seed = seed;
        run.fitness = objective.evaluate(best);
        run.makespan = measured.makespanSeconds;
        run.cost = objective.cost(best);
        run.parts = objective.parts(measured, best);
        return run;
    }

    private static void checkCapacity(int[] schedule, boolean[][] eligible, String name) {
        if (eligible == null) return;
        for (int t = 0; t < schedule.length; t++)
            if (!eligible[t][schedule[t]])
                throw new IllegalArgumentException(name + " placed a task on a VM it does not fit");
    }

    private static void addBaselines(OptimizeRequest w, boolean[][] eligible, CostModel cost,
                                     ComparisonResult result) {
        int n = w.tasks.size(), m = w.vms.size();
        long[] lengths = w.tasks.stream().mapToLong(SamogaOrchestrationService::lengthOf).toArray();
        double[] mips = w.vms.stream().mapToDouble(SamogaOrchestrationService::mipsOf).toArray();
        PricedObjective objective = PricedObjective.of(w, eligible, cost);
        result.baselines.add(baseline(objective, m, "ROUND_ROBIN", "Round-Robin",
                CapacityBaselines.roundRobin(n, m, eligible)));
        result.baselines.add(baseline(objective, m, "MIN_MIN", "Min-Min",
                CapacityBaselines.minMin(lengths, mips, eligible)));
    }

    private static BaselineResult baseline(PricedObjective objective, int vms, String key,
                                           String name, int[] schedule) {
        DecimalEncoder encoded = encode(schedule, vms);
        MultiResourceObjective.ObjectiveBreakdown measured = objective.evaluateDetailed(encoded);
        BaselineResult row = new BaselineResult();
        row.algorithm = key;
        row.name = name;
        row.fitness = objective.evaluate(encoded);
        row.makespan = measured.makespanSeconds;
        row.cost = objective.cost(encoded);
        row.parts = objective.parts(measured, encoded);
        return row;
    }

    private static DecimalEncoder encode(int[] schedule, int vms) {
        DecimalEncoder out = new DecimalEncoder(schedule.length, vms, new Random(0));
        for (int t = 0; t < schedule.length; t++) out.forceAssign(t, schedule[t]);
        return out;
    }

    // Statistics

    static List<PairResult> comparePairs(List<AlgorithmResult> algorithms) {
        List<PairResult> pairs = new ArrayList<>();
        List<double[]> differences = new ArrayList<>();
        for (int i = 0; i < algorithms.size(); i++)
            for (int j = i + 1; j < algorithms.size(); j++) {
                AlgorithmResult a = algorithms.get(i), b = algorithms.get(j);
                double[] d = new double[a.runs.size()];
                for (int k = 0; k < d.length; k++) {
                    d[k] = a.runs.get(k).fitness - b.runs.get(k).fitness;
                    // Equal schedules can differ in the last digit through rounding.
                    if (Math.abs(d[k]) < 1e-12) d[k] = 0;
                }
                PairResult pair = new PairResult();
                pair.a = a.algorithm;
                pair.b = b.algorithm;
                pair.nameA = a.name;
                pair.nameB = b.name;
                pair.meanDifference = PairedTests.mean(d);
                pair.aBetterSeeds = (int) Arrays.stream(d).filter(x -> x < 0).count();
                pair.bBetterSeeds = (int) Arrays.stream(d).filter(x -> x > 0).count();
                pair.ties = d.length - pair.aBetterSeeds - pair.bBetterSeeds;
                pairs.add(pair);
                differences.add(d);
            }

        double[] t = PairedTests.holm(differences.stream().mapToDouble(PairedTests::tTest).toArray());
        double[] w = PairedTests.holm(differences.stream().mapToDouble(PairedTests::wilcoxon).toArray());
        for (int i = 0; i < pairs.size(); i++) {
            PairResult pair = pairs.get(i);
            pair.pTTest = t[i];
            pair.pWilcoxon = w[i];
            int significant = (t[i] < SIGNIFICANCE ? 1 : 0) + (w[i] < SIGNIFICANCE ? 1 : 0);
            pair.verdict = significant == 2 ? "CLEAR" : significant == 1 ? "BORDERLINE" : "NOT_CLEAR";
            String better = pair.meanDifference <= 0 ? pair.nameA : pair.nameB;
            String worse = pair.meanDifference <= 0 ? pair.nameB : pair.nameA;
            pair.summary = switch (pair.verdict) {
                case "CLEAR" -> better + " is better than " + worse + ".";
                case "BORDERLINE" -> better + " may be better than " + worse
                        + ", but only one of the two tests agrees.";
                default -> pair.ties == differences.get(i).length
                        ? "Both gave the same result on every seed."
                        : "The gap could be chance.";
            };
        }
        return pairs;
    }

    /** "A", "A and B" or "A, B and C". */
    static String list(List<String> names) {
        int last = names.size() - 1;
        return last == 0 ? names.get(0)
                : String.join(", ", names.subList(0, last)) + " and " + names.get(last);
    }

    static String conclusion(List<AlgorithmResult> algorithms, List<PairResult> pairs) {
        AlgorithmResult best = algorithms.stream()
                .min(Comparator.comparingDouble(a -> a.meanFitness)).orElseThrow();
        List<String> beaten = new ArrayList<>(), unclear = new ArrayList<>();
        for (AlgorithmResult other : algorithms) {
            if (other == best) continue;
            PairResult pair = pairs.stream()
                    .filter(p -> (p.a.equals(best.algorithm) && p.b.equals(other.algorithm))
                            || (p.b.equals(best.algorithm) && p.a.equals(other.algorithm)))
                    .findFirst().orElseThrow();
            ("CLEAR".equals(pair.verdict) ? beaten : unclear).add(other.name);
        }
        if (beaten.isEmpty())
            return "No clear winner. " + best.name + " has the lowest average fitness, but the"
                    + " difference from " + list(unclear) + " could be chance.";
        if (unclear.isEmpty())
            return best.name + " is the clear winner on this workload. It beats "
                    + list(beaten) + ".";
        return best.name + " has the lowest average fitness and beats " + list(beaten)
                + ", but it is not clearly better than " + list(unclear) + ".";
    }

    private static void addCustomNotes(ComparisonRequest req, ComparisonResult result) {
        CustomAlgorithm c = req.custom;
        long used = Math.round(c.testRuns.stream().mapToLong(r -> r.evaluations).average().orElse(0));
        result.notes.add(c.name + " used " + used + " of " + result.evaluationsPerRun
                + " evaluations per run on average. The GAs always use all of them.");
        if (c.settings.size() < MAX_SETTINGS)
            result.notes.add(c.name + " had " + c.settings.size()
                    + (c.settings.size() == 1 ? " setting" : " settings")
                    + " to choose from. The GAs had " + MAX_SETTINGS + " each.");
        if (c.testRuns.stream().allMatch(r -> Arrays.equals(r.schedule, c.testRuns.get(0).schedule)))
            result.notes.add(c.name + " made the same schedule for every seed.");
    }

    private static void addNotes(ComparisonResult result) {
        result.notes.add("Settings were tuned on this same workload with different seeds,"
                + " so the result is about this workload and may not hold for others.");
        if (result.tasks < 20)
            result.notes.add("This workload has only " + result.tasks
                    + " tasks. Small workloads are often solved equally well by every algorithm.");
        if (result.testSeeds.size() < 10)
            result.notes.add("With fewer than 10 test seeds the tests can miss real differences.");
        for (Algorithm a : ALGORITHMS) {
            List<TuningResult> rows = result.tuning.stream()
                    .filter(t -> t.algorithm.equals(a.key())).toList();
            boolean edge = a.mode() != AlgorithmMode.SHADE
                    && (rows.get(0).chosen || rows.get(rows.size() - 1).chosen);
            boolean allEqual = rows.stream().allMatch(
                    r -> Math.abs(r.meanFitness - rows.get(0).meanFitness) < 1e-12);
            if (edge && !allEqual)
                result.notes.add("The best setting for " + a.name()
                        + " was at the edge of the range that was tried, so a better one may exist outside it.");
        }
        AlgorithmResult best = result.algorithms.stream()
                .min(Comparator.comparingDouble(a -> a.meanFitness)).orElseThrow();
        for (BaselineResult b : result.baselines)
            if (b.fitness < best.meanFitness)
                result.notes.add(b.name + " (a simple rule) scored better than every algorithm here.");
    }
}
