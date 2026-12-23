package com.saco.service;

import com.saco.execution.CapacitySupport;
import com.saco.model.ComparisonModels.*;
import com.saco.model.Models.OptimizeRequest;
import com.saco.model.SensitivityModels.*;
import com.saco.service.ComparisonService.Algorithm;
import com.saco.service.ComparisonService.Setting;
import com.saco.service.JobQueue.Job;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

/**
 * Runs every algorithm with several settings on the same seeds and measures how
 * far its mean fitness moves between the best and the worst setting.
 *
 * With change OWN the settings, seeds and budget are those of the tuning step
 * of the fair comparison, so both give the same numbers.
 */
@Service
public class SensitivityService {

    static final String OWN = "OWN", POPULATION = "POPULATION";

    private static final double SIGNIFICANCE = 0.05;
    private static final int[] POPULATION_SIZES = {10, 20, 40, 80, 160};
    private static final int RESAMPLES = 2000;
    private static final double CLEAR = 0.975;   // share of resamples that must agree

    private final JobQueue jobs;
    private final OnlineLimits limits;

    public SensitivityService(JobQueue jobs, OnlineLimits limits) {
        this.jobs = jobs;
        this.limits = limits;
    }

    public String submit(SensitivityRequest req) {
        validate(req);
        OptimizeRequest w = req.workload;
        boolean[][] eligible = w.capacityAware ? CapacitySupport.eligibility(w) : null;
        if (req.custom != null) {
            ComparisonService.validateCustomSettings(w, eligible, req.custom,
                    ComparisonService.seeds(req.seedStart, req.seeds));
            if (req.custom.settings.size() < 2)
                throw new IllegalArgumentException(req.custom.name
                        + " needs at least 2 settings to show how much they matter");
        }
        List<Algorithm> algorithms = POPULATION.equals(req.change)
                ? withPopulationSizes(w) : ComparisonService.ALGORITHMS;
        int settings = algorithms.stream().mapToInt(a -> a.settings().size()).sum();
        limits.check(w, (long) settings * req.seeds, jobs.running());
        return jobs.submit(SensitivityResult.class, settings * req.seeds,
                job -> study(req, eligible, algorithms, job));
    }

    /** Null when the id is unknown. */
    public SensitivityStatus status(String id) {
        Job<SensitivityResult> job = jobs.find(id, SensitivityResult.class);
        if (job == null) return null;
        SensitivityStatus out = new SensitivityStatus();
        out.result = job.report(out);
        return out;
    }

    public boolean stop(String id) {
        return jobs.stop(id, SensitivityResult.class);
    }

    private static void validate(SensitivityRequest req) {
        ComparisonService.validateBudget(req.workload);
        if (!OWN.equals(req.change) && !POPULATION.equals(req.change))
            throw new IllegalArgumentException("change must be OWN or POPULATION");
        if (req.seeds < 5 || req.seeds > 60)
            throw new IllegalArgumentException("seeds must be between 5 and 60");
        if (req.seedStart < 0) throw new IllegalArgumentException("Seeds cannot be negative");
        if (POPULATION.equals(req.change)) {
            int largest = POPULATION_SIZES[POPULATION_SIZES.length - 1];
            if (req.workload.maxEvaluations < 2L * largest)
                throw new IllegalArgumentException("Use at least " + 2 * largest
                        + " evaluations, so that a population of " + largest + " can evolve");
            if (req.custom != null)
                throw new IllegalArgumentException("Your own algorithm has no population size to change");
        }
    }

    /** The GAs with their default parameters, where only the population size changes. */
    private static List<Algorithm> withPopulationSizes(OptimizeRequest w) {
        List<Setting> sizes = Arrays.stream(POPULATION_SIZES)
                .mapToObj(size -> new Setting("population " + size, c -> {
                    c.populationSize = size;
                    c.fixedMr = w.fixedMr;
                })).toList();
        return ComparisonService.ALGORITHMS.stream()
                .map(a -> new Algorithm(a.key(), a.name(), a.mode(), sizes)).toList();
    }

    private SensitivityResult study(SensitivityRequest req, boolean[][] eligible,
                                    List<Algorithm> algorithms, Job<SensitivityResult> job)
            throws Exception {
        long start = System.currentTimeMillis();
        OptimizeRequest w = req.workload;
        SensitivityResult result = new SensitivityResult();
        result.change = req.change;
        result.tasks = w.tasks.size();
        result.vms = w.vms.size();
        result.populationSize = w.populationSize;
        result.evaluationsPerRun = w.maxEvaluations;
        result.balanceByVmSize = w.balanceByVmSize;
        result.seeds = ComparisonService.seeds(req.seedStart, req.seeds);

        job.phase = "Trying settings";
        List<List<Future<Run>>> runs = new ArrayList<>();
        for (Algorithm a : algorithms)
            for (Setting s : a.settings())
                runs.add(ComparisonService.startRuns(jobs, job, w, eligible, null, a, s, result.seeds));
        Iterator<List<Future<Run>>> next = runs.iterator();
        for (Algorithm a : algorithms) {
            List<SettingResult> rows = new ArrayList<>();
            for (Setting s : a.settings())
                rows.add(settingResult(s.label(), ComparisonService.collect(next.next())));
            result.algorithms.add(summarize(a.key(), a.name(), rows));
        }
        if (req.custom != null) {
            CustomAlgorithm c = req.custom;
            result.algorithms.add(summarize(ComparisonService.CUSTOM, c.name, c.settings.stream()
                    .map(s -> settingResult(s.label, ComparisonService.score(w, c.name, s.runs))).toList()));
        }

        double[] p = PairedTests.holm(result.algorithms.stream()
                .mapToDouble(a -> PairedTests.friedman(fitness(a))).toArray());
        for (int i = 0; i < p.length; i++) {
            result.algorithms.get(i).pSettings = p[i];
            result.algorithms.get(i).settingsMatter = p[i] < SIGNIFICANCE;
        }
        result.conclusion = conclusion(result.algorithms);
        addNotes(req, result);
        result.runtimeMs = System.currentTimeMillis() - start;
        return result;
    }

    private static SettingResult settingResult(String label, List<Run> runs) {
        double[] fitness = ComparisonService.fitness(runs);
        SettingResult row = new SettingResult();
        row.setting = label;
        row.runs = runs;
        row.meanFitness = PairedTests.mean(fitness);
        row.sdFitness = PairedTests.sd(fitness);
        return row;
    }

    static AlgorithmSensitivity summarize(String key, String name, List<SettingResult> settings) {
        AlgorithmSensitivity row = new AlgorithmSensitivity();
        row.algorithm = key;
        row.name = name;
        row.settings = settings;
        for (int i = 1; i < settings.size(); i++) {
            if (settings.get(i).meanFitness < settings.get(row.best).meanFitness) row.best = i;
            if (settings.get(i).meanFitness > settings.get(row.worst).meanFitness) row.worst = i;
        }
        double best = settings.get(row.best).meanFitness;
        row.range = settings.get(row.worst).meanFitness - best;
        row.averageLoss = settings.stream().mapToDouble(s -> s.meanFitness).average().orElseThrow() - best;
        return row;
    }

    /** One row per setting, one column per seed. */
    private static double[][] fitness(AlgorithmSensitivity a) {
        return a.settings.stream().map(s -> ComparisonService.fitness(s.runs)).toArray(double[][]::new);
    }

    static String conclusion(List<AlgorithmSensitivity> algorithms) {
        if (algorithms.stream().allMatch(a -> a.range < 1e-12))
            return "Changing the settings made no difference on this workload.";
        AlgorithmSensitivity least = algorithms.stream()
                .min(Comparator.comparingDouble(a -> a.range)).orElseThrow();
        List<String> clear = new ArrayList<>(), unclear = new ArrayList<>();
        for (AlgorithmSensitivity other : algorithms)
            if (other != least) (movesLess(least, other) ? clear : unclear).add(other.name);

        String text = least.name + " moves least when the settings change: "
                + String.format(Locale.ROOT, "%.4f", least.range)
                + " between its best and worst setting.";
        if (!clear.isEmpty()) text += " That is clearly less than " + ComparisonService.list(clear) + ".";
        if (!unclear.isEmpty())
            text += " The gap to " + ComparisonService.list(unclear) + " could be chance.";
        return text;
    }

    /**
     * Would the order hold with other seeds? Draws the seeds again with
     * replacement many times and counts how often a still moves less than b.
     */
    private static boolean movesLess(AlgorithmSensitivity a, AlgorithmSensitivity b) {
        double[][] first = fitness(a), second = fitness(b);
        int seeds = first[0].length, agree = 0;
        Random random = new Random(1);
        for (int i = 0; i < RESAMPLES; i++) {
            int[] drawn = random.ints(seeds, 0, seeds).toArray();
            if (range(first, drawn) < range(second, drawn)) agree++;
        }
        return agree >= CLEAR * RESAMPLES;
    }

    private static double range(double[][] settings, int[] drawn) {
        double[] sums = Arrays.stream(settings)
                .mapToDouble(row -> IntStream.of(drawn).mapToDouble(i -> row[i]).sum()).toArray();
        return (Arrays.stream(sums).max().orElseThrow() - Arrays.stream(sums).min().orElseThrow())
                / drawn.length;
    }

    private static void addNotes(SensitivityRequest req, SensitivityResult result) {
        AlgorithmSensitivity best = result.algorithms.stream()
                .min(Comparator.comparingDouble(a -> a.settings.get(a.best).meanFitness)).orElseThrow();
        result.notes.add("The lowest mean fitness of all is " + String.format(Locale.ROOT, "%.4f",
                best.settings.get(best.best).meanFitness) + ", from " + best.name + " with "
                + best.settings.get(best.best).setting
                + ". An algorithm that moves little is not automatically the best one.");
        if (OWN.equals(req.change))
            result.notes.add("The size of the move depends on the settings that are tried. The algorithms have"
                    + " different parameters, so their lists cannot be equally wide. Name the settings when you"
                    + " report the numbers.");
        else
            result.notes.add("Every run has the same number of evaluations, so a larger population gets fewer"
                    + " generations. The other parameters stay at their defaults, not at tuned values.");
        if (req.custom != null && req.custom.settings.size() < ComparisonService.MAX_SETTINGS)
            result.notes.add(req.custom.name + " has " + req.custom.settings.size()
                    + " settings and the GAs have " + ComparisonService.MAX_SETTINGS
                    + ". Fewer settings usually give a smaller move.");
        result.notes.add("The result is about this workload and may not hold for others.");
    }
}
