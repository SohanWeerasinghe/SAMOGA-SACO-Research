package com.saco.service;

import com.saco.execution.CapacitySupport;
import com.saco.model.LessonModels.*;
import com.saco.model.Models.ObjectiveWeights;
import com.saco.model.Models.OptimizeRequest;
import com.samoga.encoder.DecimalEncoder;
import com.samoga.engine.FitnessAdaptiveRates;
import com.samoga.engine.MultiResourceObjective;
import com.samoga.engine.SamogaEngine;
import com.samoga.engine.SamogaEngine.AlgorithmMode;
import com.samoga.engine.ShadeArchive;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.DoubleStream;
import java.util.stream.IntStream;

/**
 * Explains one generation of a SAMOGA run for the teaching mode.
 *
 * The engine does not report its single steps, so this class repeats the run
 * with the same seed and the engine's own operators and writes every step
 * down. It then runs the engine itself and compares every schedule both of
 * them scored. A lesson is only returned when all of them are the same.
 */
@Service
public class LessonService {

    static final int MAX_TASKS = 24, MAX_VMS = 8, MAX_POPULATION = 30;

    /**
     * The engine has two rules that cannot act this early: it stops after 30
     * generations without progress, and it moves tasks that stayed on a crowded
     * VM for more than 50 generations. The lesson leaves both out.
     */
    static final int MAX_GENERATION = 30;

    public Lesson explain(LessonRequest req) {
        OptimizeRequest w = req.workload;
        validate(req);
        boolean[][] eligible = w.capacityAware ? CapacitySupport.eligibility(w) : null;
        SamogaEngine.Config config = config(w, eligible, req.generation);

        Replay replay = new Replay(w, config);
        for (int g = 1; g < req.generation; g++) replay.generation(null);
        Lesson lesson = describe(w, req.generation);
        replay.generation(lesson);
        lesson.history = replay.history;
        lesson.checkedSchedules = compareWithEngine(w, config, replay);
        return lesson;
    }

    private static void validate(LessonRequest req) {
        OptimizeRequest w = req.workload;
        if (w.tasks.size() > MAX_TASKS || w.vms.size() > MAX_VMS)
            throw new IllegalArgumentException("Teaching mode shows at most " + MAX_TASKS
                    + " tasks and " + MAX_VMS + " VMs");
        if (w.populationSize < 4 || w.populationSize > MAX_POPULATION)
            throw new IllegalArgumentException("The population must be between 4 and " + MAX_POPULATION);
        if (req.generation < 1 || req.generation > MAX_GENERATION)
            throw new IllegalArgumentException("The generation must be between 1 and " + MAX_GENERATION);
        if (w.seed == null) throw new IllegalArgumentException("A random seed is required");
    }

    private static SamogaEngine.Config config(OptimizeRequest w, boolean[][] eligible, int generations) {
        SamogaEngine.Config c = new SamogaEngine.Config();
        c.algorithmMode = AlgorithmMode.valueOf(w.algorithmMode.toUpperCase(Locale.ROOT));
        c.populationSize = w.populationSize;
        c.maxGenerations = generations;
        c.fixedCr = w.fixedCr;
        c.fixedMr = w.fixedMr;
        c.seed = w.seed;
        c.eligibleVms = eligible;
        c.verbose = false;
        return c;
    }

    private static Lesson describe(OptimizeRequest w, int generation) {
        Lesson lesson = new Lesson();
        lesson.algorithm = w.algorithmMode.toUpperCase(Locale.ROOT);
        lesson.generation = generation;
        lesson.lastGeneration = MAX_GENERATION;
        lesson.seed = w.seed;
        for (int t = 0; t < w.tasks.size(); t++)
            lesson.tasks.add(w.tasks.get(t).id != null ? w.tasks.get(t).id : "task-" + t);
        for (int v = 0; v < w.vms.size(); v++)
            lesson.vms.add(w.vms.get(v).id != null ? w.vms.get(v).id : "vm-" + v);
        lesson.seconds = w.tasks.stream().map(t -> w.vms.stream()
                .mapToDouble(v -> SamogaOrchestrationService.lengthOf(t) / SamogaOrchestrationService.mipsOf(v))
                .toArray()).toArray(double[][]::new);
        ObjectiveWeights weights = w.weights != null ? w.weights : new ObjectiveWeights();
        lesson.terms.add(new Term("Makespan", weights.cpu));
        if (weights.cpuBalance > 0) lesson.terms.add(new Term("CPU balance", weights.cpuBalance));
        lesson.terms.add(new Term("RAM balance", weights.ram));
        lesson.terms.add(new Term("Storage balance", weights.storage));
        lesson.terms.add(new Term("Bandwidth balance", weights.bandwidth));
        lesson.terms.add(new Term("Task fairness", weights.fairness));
        return lesson;
    }

    /** Runs the engine and returns how many schedules were compared. */
    private static int compareWithEngine(OptimizeRequest w, SamogaEngine.Config config, Replay replay) {
        List<int[]> scored = new ArrayList<>();
        MultiResourceObjective objective = SamogaOrchestrationService.buildObjective(w,
                (tasks, vms) -> new MultiResourceObjective(tasks, vms) {
                    @Override public double evaluate(DecimalEncoder schedule) {
                        scored.add(schedule.getChromosome());
                        return super.evaluate(schedule);
                    }
                });
        SamogaEngine engine = new SamogaEngine(w.tasks.size(), w.vms.size(), objective, config);
        engine.optimize();
        boolean same = scored.size() == replay.scored.size()
                && IntStream.range(0, scored.size())
                        .allMatch(i -> Arrays.equals(scored.get(i), replay.scored.get(i)))
                && engine.getBestFitness() == replay.best;
        if (!same) throw new IllegalStateException("The lesson does not match the SAMOGA engine");
        return scored.size();
    }

    /** The random numbers of a run. It remembers the draws, so that they can be explained. */
    private static final class Draws extends Random {
        final List<Integer> ints = new ArrayList<>();
        final List<Boolean> booleans = new ArrayList<>();
        final List<Double> doubles = new ArrayList<>();

        Draws(long seed) { super(seed); }

        void forget() {
            ints.clear();
            booleans.clear();
            doubles.clear();
        }

        @Override public int nextInt(int bound) {
            int value = super.nextInt(bound);
            ints.add(value);
            return value;
        }

        @Override public boolean nextBoolean() {
            boolean value = super.nextBoolean();
            booleans.add(value);
            return value;
        }

        @Override public double nextDouble() {
            double value = super.nextDouble();
            doubles.add(value);
            return value;
        }
    }

    /** The same steps in the same order as SamogaEngine. */
    private static final class Replay {
        final SamogaEngine.Config config;
        final MultiResourceObjective objective;
        final boolean cpuBalance;
        final Draws random;
        final ShadeArchive memory;
        final int tasks;
        final int vms;
        final List<int[]> scored = new ArrayList<>();
        final List<Double> history = new ArrayList<>();
        DecimalEncoder[] population;
        double[] fitness;
        double best = Double.MAX_VALUE;
        int memorySlot;

        Replay(OptimizeRequest w, SamogaEngine.Config config) {
            this.config = config;
            tasks = w.tasks.size();
            vms = w.vms.size();
            objective = SamogaOrchestrationService.buildObjective(w);
            cpuBalance = w.weights != null && w.weights.cpuBalance > 0;
            random = new Draws(config.seed);
            memory = new ShadeArchive(config.shadeArchiveSize, random);
            memory.setMrSpread(config.shadeMrSpread);

            population = new DecimalEncoder[config.populationSize];
            for (int i = 0; i < population.length; i++) {
                population[i] = new DecimalEncoder(tasks, vms, random);
                if (i == 0) population[i].initRoundRobin();
                else population[i].randomize();
            }
            for (DecimalEncoder schedule : population) repair(schedule);
            fitness = new double[population.length];
            for (int i = 0; i < fitness.length; i++) fitness[i] = score(population[i]);
            updateBest();
        }

        /** Runs one generation. The lesson may be null. */
        void generation(Lesson lesson) {
            int size = population.length;
            AlgorithmMode mode = config.algorithmMode;
            double bestNow = Arrays.stream(fitness).min().orElseThrow();
            double sum = 0;
            for (double f : fitness) sum += f;
            double mean = Math.max(sum / size, bestNow);

            Integer[] order = IntStream.range(0, size).boxed().toArray(Integer[]::new);
            Arrays.sort(order, Comparator.comparingDouble(i -> fitness[i]));

            Memory seen = new Memory();
            seen.crBefore = memory.getCrHistory();
            seen.mrBefore = memory.getMrHistory();
            if (lesson != null) {
                for (int i = 0; i < size; i++) lesson.population.add(schedule(population[i], fitness[i]));
                lesson.bestBefore = best;
                lesson.meanBefore = mean;
            }

            DecimalEncoder[] next = new DecimalEncoder[size];
            double[] nextFitness = new double[size];
            int elite = (int) (size * config.eliteRatio);
            for (int e = 0; e < elite; e++) {
                next[e] = population[order[e]].copy();
                nextFitness[e] = fitness[order[e]];
                if (lesson != null) lesson.kept.add(order[e]);
            }

            for (int i = elite; i < size; i++) {
                Child child = new Child();
                child.drawnA = drawTournament();
                child.parentA = winner(child.drawnA);
                child.drawnB = drawTournament();
                child.parentB = winner(child.drawnB);
                chooseRates(child, mode, mean, bestNow);

                DecimalEncoder a = population[child.parentA], b = population[child.parentB];
                child.crossed = random.nextDouble() < child.cr;
                random.forget();
                DecimalEncoder schedule = child.crossed ? a.uniformCrossover(b) : a.copy();
                if (child.crossed) {
                    child.fromB = new boolean[tasks];
                    for (int t = 0; t < tasks; t++) child.fromB[t] = !random.booleans.get(t);
                }
                child.afterCrossover = schedule.getChromosome();

                random.forget();
                schedule.mutate(child.mr);
                for (int t = 0, hit = 0; t < tasks; t++)
                    if (random.doubles.get(t) < child.mr)
                        child.mutations.add(new Mutation(t, child.afterCrossover[t], random.ints.get(hit++)));
                child.repairs = repair(schedule);

                double score = score(schedule);
                double parent = fitness[child.parentA];
                child.result = schedule(schedule, score);
                child.better = score < parent;
                if (child.better && mode == AlgorithmMode.SHADE)
                    memory.recordSuccess(child.cr, child.mr, parent - score);
                next[i] = child.better ? schedule : a.copy();
                nextFitness[i] = child.better ? score : parent;
                if (lesson != null) lesson.children.add(child);
            }

            population = next;
            fitness = nextFitness;
            if (mode == AlgorithmMode.SHADE) {
                int commits = memory.getCommitCount();
                memory.commitGeneration();
                if (memory.getCommitCount() > commits) seen.slot = commits % config.shadeArchiveSize;
            }
            updateBest();

            if (lesson == null) return;
            for (int i = 0; i < size; i++) lesson.next.add(schedule(population[i], fitness[i]));
            lesson.bestAfter = best;
            lesson.meanAfter = Arrays.stream(fitness).average().orElseThrow();
            if (mode == AlgorithmMode.SHADE) {
                seen.crAfter = memory.getCrHistory();
                seen.mrAfter = memory.getMrHistory();
                lesson.memory = seen;
            }
        }

        private int[] drawTournament() {
            random.forget();
            for (int k = 0; k < config.tournamentSize; k++) random.nextInt(population.length);
            return random.ints.stream().mapToInt(Integer::intValue).toArray();
        }

        private int winner(int[] drawn) {
            int winner = drawn[0];
            for (int candidate : drawn) if (fitness[candidate] < fitness[winner]) winner = candidate;
            return winner;
        }

        private void chooseRates(Child child, AlgorithmMode mode, double mean, double bestNow) {
            switch (mode) {
                case SHADE -> {
                    random.forget();
                    child.cr = memory.sampleCrossoverRate();
                    child.crSlot = random.ints.get(0);
                    random.forget();
                    child.mr = memory.sampleMutationRate();
                    child.mrSlot = random.ints.get(0);
                }
                case FITNESS_ADAPTIVE -> {
                    child.cr = FitnessAdaptiveRates.crossoverRate(
                            fitness[child.parentA], fitness[child.parentB], mean, bestNow);
                    child.mr = FitnessAdaptiveRates.mutationRate(
                            fitness[child.parentA], mean, bestNow, config.adaptiveMrFactor);
                }
                case FIXED -> {
                    child.cr = config.fixedCr;
                    child.mr = config.fixedMr;
                }
            }
        }

        /** Moves every task whose VM is too small for it to a random VM that fits. */
        private List<Mutation> repair(DecimalEncoder schedule) {
            List<Mutation> moved = new ArrayList<>();
            if (config.eligibleVms == null) return moved;
            for (int t = 0; t < tasks; t++) {
                boolean[] fits = config.eligibleVms[t];
                int from = schedule.getVmForTask(t);
                if (fits[from]) continue;
                int[] allowed = IntStream.range(0, vms).filter(v -> fits[v]).toArray();
                int to = allowed[random.nextInt(allowed.length)];
                schedule.forceAssign(t, to);
                moved.add(new Mutation(t, from, to));
            }
            return moved;
        }

        private double score(DecimalEncoder schedule) {
            scored.add(schedule.getChromosome());
            return objective.evaluate(schedule);
        }

        private void updateBest() {
            for (double f : fitness) best = Math.min(best, f);
            history.add(best);
        }

        private Schedule schedule(DecimalEncoder encoder, double score) {
            Schedule out = new Schedule();
            out.vms = encoder.getChromosome();
            out.fitness = score;
            MultiResourceObjective.ObjectiveBreakdown parts = objective.evaluateDetailed(encoder);
            DoubleStream.Builder values = DoubleStream.builder().add(parts.makespan);
            if (cpuBalance) values.add(parts.cpuImbalance);
            out.parts = values.add(parts.ramImbalance).add(parts.storageImbalance)
                    .add(parts.bwImbalance).add(parts.fairnessPenalty).build().toArray();
            return out;
        }
    }
}
