package com.samoga.engine;

import com.samoga.encoder.DecimalEncoder;
import com.samoga.metrics.GenerationStats;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

/**
 * SAMOGA Engine - Self-Adaptive Multi-Objective Genetic Algorithm.
 *
 * <p>Core algorithm loop:
 * <ol>
 *   <li>Initialize population of {@link DecimalEncoder} chromosomes</li>
 *   <li>Evaluate each individual using {@link MultiResourceObjective}</li>
 *   <li>Select parents via tournament; each offspring samples its own CR and MR
 *       (from {@link ShadeArchive} in SHADE mode) and is produced via crossover + mutation</li>
 *   <li>Replace parent if offspring improves fitness; record (CR, MR, Δf) success</li>
 *   <li>Commit successful parameters to SHADE archive</li>
 *   <li>Apply fairness aging credits to prevent task starvation</li>
 *   <li>Repeat until max generations or convergence</li>
 * </ol>
 *
 * <p>The engine is decoupled from CloudSim: it works on abstract task/VM indices.
 * The CloudSim broker translates between CloudSim Cloudlet objects and these indices.
 */
public class SamogaEngine {

    // -------------------------------------------------------------------------
    // Configuration
    // -------------------------------------------------------------------------

    public enum AlgorithmMode {
        SHADE,
        FIXED,
        FITNESS_ADAPTIVE
    }

    public static class Config {
        public AlgorithmMode algorithmMode = AlgorithmMode.SHADE;
        public double fixedCr = 0.50;
        public double fixedMr = 0.05;
        public int    populationSize   = 100;
        public int    maxGenerations   = 500;
        /** Zero disables the objective-evaluation budget. */
        public long maxEvaluations = 0;
        public int    tournamentSize   = 3;
        public int    shadeArchiveSize = 10;
        public double shadeMrSpread    = 0.1;    // spread of SHADE's MR draw
        public double adaptiveMrFactor = 1.0;    // scales the fitness-adaptive MR range
        public double eliteRatio       = 0.10;   // top 10% survive unchanged
        public double fairnessMultiplier = 0.9;  // fitness bonus for long-waiting tasks
        public int    starvationThreshold = 50;  // gens without assignment = starving
        public double convergenceThreshold = 1e-6;  // stop if best fitness change < this
        public int    convergenceWindow    = 30;     // over this many generations
        public boolean verbose = true;
        /** Null retains unseeded behavior; set explicitly for experiments. */
        public Long seed = null;
        /** Optional allowed task-to-VM assignments. */
        public boolean[][] eligibleVms = null;

        @Override public String toString() {
            return String.format(
                "Config{pop=%d, maxGen=%d, archive=%d, elite=%.0f%%, fairness=%.2f}",
                populationSize, maxGenerations, shadeArchiveSize,
                eliteRatio * 100, fairnessMultiplier);
        }
    }

    // -------------------------------------------------------------------------
    // State
    // -------------------------------------------------------------------------

    private final Config               config;
    private final int                  numTasks;
    private final int                  numVms;
    private final MultiResourceObjective objective;
    private final ShadeArchive         shade;
    private final Random               rng;
    private final boolean[][] eligibleVms;

    private DecimalEncoder[]           population;
    private double[]                   fitness;
    private int[]                      taskWaitGenerations;   // for fairness aging

    private DecimalEncoder             bestIndividual;
    private double                     bestFitness = Double.MAX_VALUE;
    private final List<GenerationStats> history = new ArrayList<>();
    private final List<ShadeGenerationAudit> shadeAuditHistory = new ArrayList<>();

    // -------------------------------------------------------------------------
    // Construction
    // -------------------------------------------------------------------------

    public SamogaEngine(int numTasks, int numVms,
                        MultiResourceObjective objective,
                        Config config) {
        if (numTasks <= 0 || numVms <= 0 || config.populationSize < 2
                || config.maxGenerations < 0 || config.tournamentSize <= 0
                || config.algorithmMode == null
                || !Double.isFinite(config.fixedCr)
                || config.fixedCr < 0.0 || config.fixedCr > 1.0
                || !Double.isFinite(config.fixedMr)
                || config.fixedMr < 0.0 || config.fixedMr > 1.0
                || config.maxEvaluations < 0
                || (config.maxEvaluations > 0
                    && config.maxEvaluations < config.populationSize)
                || !Double.isFinite(config.adaptiveMrFactor)
                || config.adaptiveMrFactor <= 0 || config.adaptiveMrFactor > 10
                || config.shadeArchiveSize <= 0 || config.convergenceWindow <= 0
                || !Double.isFinite(config.eliteRatio) || config.eliteRatio < 0 || config.eliteRatio >= 1)
            throw new IllegalArgumentException("Invalid problem dimensions or GA configuration");
        this.eligibleVms = copyEligibility(config.eligibleVms, numTasks, numVms);
        this.numTasks  = numTasks;
        this.numVms    = numVms;
        this.objective = objective;
        this.config    = config;
        this.rng       = config.seed == null ? new Random() : new Random(config.seed);
        this.shade     = new ShadeArchive(config.shadeArchiveSize, rng);
        this.shade.setMrSpread(config.shadeMrSpread);
        this.taskWaitGenerations = new int[numTasks];
    }

    // -------------------------------------------------------------------------
    // Main entry point
    // -------------------------------------------------------------------------

    /**
     * Run the full SAMOGA optimization loop.
     *
     * @return the best {@link DecimalEncoder} found (task→VM mapping)
     */
    public DecimalEncoder optimize() {
        log("SAMOGA starting. " + config);
        log(String.format("Problem: %d tasks × %d VMs", numTasks, numVms));

        initializePopulation();
        evaluateAll();
        updateBest();

        double[] recentBest = new double[config.convergenceWindow];
        Arrays.fill(recentBest, Double.MAX_VALUE);

        for (int gen = 0; gen < config.maxGenerations; gen++) {
            if (budgetExhausted()) break;
            boolean shadeMode = config.algorithmMode == AlgorithmMode.SHADE;
            // FIXED uses the configured rates. FITNESS_ADAPTIVE and SHADE set
            // rates per offspring inside runGeneration; the values returned
            // here are the generation means, used only for reporting.
            double cr = config.fixedCr;
            double mr = config.fixedMr;

            ShadeGenerationAudit audit = shadeMode
                    ? new ShadeGenerationAudit(gen, shade)
                    : null;

            double[] usedRates = runGeneration(cr, mr, gen, audit);
            if (config.algorithmMode != AlgorithmMode.FIXED) {
                cr = usedRates[0];
                mr = usedRates[1];
            }
            if (shadeMode) {
                shade.commitGeneration();
                audit.finish(shade);
                shadeAuditHistory.add(audit);
            }

            applyFairnessAging(gen);
            updateBest();

            GenerationStats stats = collectStats(gen, cr, mr);
            history.add(stats);
            recentBest[gen % config.convergenceWindow] = bestFitness;

            if (gen % 50 == 0 || gen == config.maxGenerations - 1) {
                log(String.format("Gen %4d | F=%.6f | CR=%.3f | MR=%.4f | %s",
                        gen, bestFitness, cr, mr,
                        objective.evaluateDetailed(bestIndividual)));
            }

            if (gen >= config.convergenceWindow && hasConverged(recentBest)) {
                log("Convergence detected at generation " + gen + ". Stopping.");
                break;
            }
        }

        log("SAMOGA complete. Best fitness: " + bestFitness);
        return bestIndividual.copy();
    }

    // -------------------------------------------------------------------------
    // Initialization
    // -------------------------------------------------------------------------

    private void initializePopulation() {
        population = new DecimalEncoder[config.populationSize];
        fitness    = new double[config.populationSize];

        // First individual: round-robin (good load-balanced baseline)
        population[0] = new DecimalEncoder(numTasks, numVms, rng);
        population[0].initRoundRobin();

        // Rest: random
        for (int i = 1; i < config.populationSize; i++) {
            population[i] = new DecimalEncoder(numTasks, numVms, rng);
            population[i].randomize();
        }
        for (DecimalEncoder individual : population) repairEligibility(individual);
    }

    private static boolean[][] copyEligibility(boolean[][] source, int tasks, int vms) {
        if (source == null) return null;
        if (source.length != tasks) throw new IllegalArgumentException("Eligibility task count mismatch");
        boolean[][] copy = new boolean[tasks][vms];
        for (int t=0; t<tasks; t++) {
            if (source[t] == null || source[t].length != vms)
                throw new IllegalArgumentException("Eligibility VM count mismatch");
            int allowed=0;
            for (int v=0; v<vms; v++) {
                copy[t][v]=source[t][v];
                if (source[t][v]) allowed++;
            }
            if (allowed==0) throw new IllegalArgumentException("No eligible VM for task index " + t);
        }
        return copy;
    }

    private void repairEligibility(DecimalEncoder individual) {
        if (eligibleVms == null) return;
        for (int t=0; t<numTasks; t++) {
            if (eligibleVms[t][individual.getVmForTask(t)]) continue;
            List<Integer> allowed = new ArrayList<>();
            for (int v=0; v<numVms; v++) if (eligibleVms[t][v]) allowed.add(v);
            individual.forceAssign(t, allowed.get(rng.nextInt(allowed.size())));
        }
    }

    private long objectiveEvaluationCount = 0;

    private boolean budgetExhausted() {
        return config.maxEvaluations > 0
                && objectiveEvaluationCount >= config.maxEvaluations;
    }

    private double evaluateCounted(DecimalEncoder individual) {
        if (budgetExhausted()) {
            throw new IllegalStateException("Objective-evaluation budget exhausted");
        }
        double result = objective.evaluate(individual);
        objectiveEvaluationCount++;
        return result;
    }

    private void evaluateAll() {
        for (int i = 0; i < config.populationSize; i++) {
            fitness[i] = evaluateCounted(population[i]);
        }
    }

    // -------------------------------------------------------------------------
    // Generation loop
    // -------------------------------------------------------------------------

    private double[] runGeneration(
            double cr, double mr, int generation,
            ShadeGenerationAudit audit) {
        int eliteCount = (int)(config.populationSize * config.eliteRatio);

        boolean fitnessAdaptive =
                config.algorithmMode == AlgorithmMode.FITNESS_ADAPTIVE;
        boolean shadeMode = config.algorithmMode == AlgorithmMode.SHADE;

        double meanFitness = 0.0;
        double generationBest = Double.POSITIVE_INFINITY;

        if (fitnessAdaptive) {
            for (double value : fitness) {
                meanFitness += value;
                generationBest = Math.min(generationBest, value);
            }
            meanFitness /= fitness.length;

            // Protect the minimization invariant against
            // floating-point rounding in homogeneous populations.
            meanFitness = Math.max(meanFitness, generationBest);
        }

        double totalCr = 0.0;
        double totalMr = 0.0;
        int offspringCount = 0;

        // Sort population indices by fitness (ascending = better)
        Integer[] indices = sortedIndices();

        // Preserve elite individuals
        DecimalEncoder[] newPop = new DecimalEncoder[config.populationSize];
        double[] newFit         = new double[config.populationSize];
        for (int e = 0; e < eliteCount; e++) {
            int idx = indices[e];
            newPop[e] = population[idx].copy();
            newFit[e] = fitness[idx];
        }

        // Generate offspring for the rest
        for (int i = eliteCount; i < config.populationSize; i++) {
            if (budgetExhausted()) {
                for (int j = i; j < config.populationSize; j++) {
                    newPop[j] = population[indices[j]].copy();
                    newFit[j] = fitness[indices[j]];
                }
                break;
            }
            // Tournament selection of two parents
            int p1 = tournamentSelect(indices);
            int p2 = tournamentSelect(indices);

            double offspringCr;
            double offspringMr;
            if (shadeMode) {
                // SHADE/SHAGA: every offspring draws its own CR and MR from a
                // randomly chosen memory slot (Tanabe & Fukunaga 2013;
                // Stanovov et al. 2019), so the memory can learn which values
                // succeed.
                offspringCr = shade.sampleCrossoverRate();
                offspringMr = shade.sampleMutationRate();
            } else if (fitnessAdaptive) {
                offspringCr = FitnessAdaptiveRates.crossoverRate(
                        fitness[p1], fitness[p2],
                        meanFitness, generationBest);
                offspringMr = FitnessAdaptiveRates.mutationRate(
                        fitness[p1], meanFitness, generationBest,
                        config.adaptiveMrFactor);
            } else {
                offspringCr = cr;
                offspringMr = mr;
            }

            if (fitnessAdaptive || shadeMode) {
                totalCr += offspringCr;
                totalMr += offspringMr;
                offspringCount++;
            }

            // Crossover
            DecimalEncoder offspring = (rng.nextDouble() < offspringCr)
                    ? population[p1].uniformCrossover(population[p2])
                    : population[p1].copy();

            // Mutation
            offspring.mutate(offspringMr);
            repairEligibility(offspring);

            double offFitness = evaluateCounted(offspring);
            double parentFitness = fitness[p1];

            if (audit != null) {
                audit.recordComparison(
                        offspringCr, offspringMr, parentFitness, offFitness);
            }

            // Greedy replacement: offspring replaces parent if better
            if (offFitness < parentFitness) {
                if (shadeMode) {
                    // Credit the success to the values that produced it.
                    shade.recordSuccess(
                            offspringCr, offspringMr,
                            parentFitness - offFitness);
                }
                newPop[i] = offspring;
                newFit[i] = offFitness;
            } else {
                newPop[i] = population[p1].copy();
                newFit[i] = parentFitness;
            }
        }

        population = newPop;
        fitness    = newFit;

        if (fitnessAdaptive && offspringCount > 0) {
            double averageCr = totalCr / offspringCount;
            double averageMr = totalMr / offspringCount;

            // Keep recorded averages within the valid adaptive
            // ranges despite floating-point accumulation error.
            averageCr = Math.max(0.50, Math.min(0.90, averageCr));
            averageMr = Math.max(0.01 * config.adaptiveMrFactor,
                    Math.min(0.10 * config.adaptiveMrFactor, averageMr));

            return new double[] { averageCr, averageMr };
        }

        if (shadeMode) {
            if (offspringCount == 0) {
                return new double[] { Double.NaN, Double.NaN };
            }
            return new double[] {
                    totalCr / offspringCount, totalMr / offspringCount };
        }

        return new double[] { cr, mr };
    }

    // -------------------------------------------------------------------------
    // Fairness & anti-starvation
    // -------------------------------------------------------------------------

    /**
     * Aging credit mechanism: tasks that have stayed on an overloaded VM (by
     * task count) for more than {@code config.starvationThreshold} generations
     * in the current best schedule are moved to an underloaded VM.
     *
     * <p>The moves are applied to a <em>copy</em> of the best schedule, which is
     * evaluated once (one unit of the evaluation budget). The copy replaces the
     * best schedule only if its fitness is no worse, so this step can never make
     * the reported best solution worse than one already found. Wait counters of
     * the moved tasks are reset either way, so a rejected rescue is not retried
     * every generation.
     */
    private void applyFairnessAging(int currentGen) {
        if (bestIndividual == null) return;

        // Count tasks per VM in the current best schedule
        int[] taskCountPerVm = new int[numVms];
        for (int t = 0; t < numTasks; t++) {
            taskCountPerVm[bestIndividual.getVmForTask(t)]++;
        }
        double avgTasksPerVm = (double) numTasks / numVms;

        // Identify overloaded VMs (>20% above average)
        boolean[] overloaded = new boolean[numVms];
        boolean[] underloaded = new boolean[numVms];
        for (int v = 0; v < numVms; v++) {
            overloaded[v]  = taskCountPerVm[v] > avgTasksPerVm * 1.2;
            underloaded[v] = taskCountPerVm[v] < avgTasksPerVm * 0.8;
        }

        // Find first underloaded VM for rescue target
        int rescueVm = -1;
        for (int v = 0; v < numVms; v++) {
            if (underloaded[v]) { rescueVm = v; break; }
        }
        if (rescueVm < 0) return;  // no underloaded VM, nothing to do

        DecimalEncoder candidate = null;
        int rescued = 0;
        for (int t = 0; t < numTasks; t++) {
            int currentVm = bestIndividual.getVmForTask(t);
            if (overloaded[currentVm]) {
                taskWaitGenerations[t]++;
            } else {
                taskWaitGenerations[t] = 0;
            }

            if (taskWaitGenerations[t] > config.starvationThreshold
                    && (eligibleVms == null || eligibleVms[t][rescueVm])) {
                if (candidate == null) candidate = bestIndividual.copy();
                candidate.forceAssign(t, rescueVm);
                taskWaitGenerations[t] = 0;
                rescued++;
            }
        }

        if (candidate == null || budgetExhausted()) return;

        double candidateFitness = evaluateCounted(candidate);
        boolean accepted = candidateFitness <= bestFitness;
        if (accepted) {
            bestIndividual = candidate;
            bestFitness = candidateFitness;
        }
        fairnessRescueAttempts++;
        if (accepted) fairnessRescuesAccepted++;

        log(String.format(
                "  [Fairness] Gen %d: moved %d starving tasks to VM %d -> %s (F=%.6f)",
                currentGen, rescued, rescueVm,
                accepted ? "accepted" : "rejected, best kept", candidateFitness));
    }

    private int fairnessRescueAttempts = 0;
    private int fairnessRescuesAccepted = 0;

    /** Number of fairness-aging candidates evaluated (each costs one evaluation). */
    public int getFairnessRescueAttempts() { return fairnessRescueAttempts; }

    /** Number of fairness-aging candidates that were no worse and replaced the best. */
    public int getFairnessRescuesAccepted() { return fairnessRescuesAccepted; }

    // -------------------------------------------------------------------------
    // Convergence & bookkeeping
    // -------------------------------------------------------------------------

    private void updateBest() {
        for (int i = 0; i < config.populationSize; i++) {
            if (fitness[i] < bestFitness) {
                bestFitness    = fitness[i];
                bestIndividual = population[i].copy();
            }
        }
    }

    private boolean hasConverged(double[] recentBest) {
        double min = Double.MAX_VALUE, max = Double.MIN_VALUE;
        for (double v : recentBest) {
            if (v < min) min = v;
            if (v > max) max = v;
        }
        return (max - min) < config.convergenceThreshold;
    }

    private GenerationStats collectStats(int gen, double cr, double mr) {
        double sum = 0, min = Double.MAX_VALUE, max = 0;
        for (double f : fitness) {
            sum += f;
            if (f < min) min = f;
            if (f > max) max = f;
        }
        GenerationStats s = new GenerationStats();
        s.generation  = gen;
        s.bestFitness = bestFitness;
        s.meanFitness = sum / config.populationSize;
        s.worstFitness = max;
        s.cr          = cr;
        s.mr          = mr;
        s.meanArchiveCr = config.algorithmMode == AlgorithmMode.SHADE
                ? shade.getMeanCr() : Double.NaN;
        s.meanArchiveMr = config.algorithmMode == AlgorithmMode.SHADE
                ? shade.getMeanMr() : Double.NaN;
        MultiResourceObjective.ObjectiveBreakdown bd =
                objective.evaluateDetailed(bestIndividual);

        s.makespan = bd.makespan;
        s.cpuImbalance = bd.cpuImbalance;
        s.ramImbalance = bd.ramImbalance;
        s.storageImbalance = bd.storageImbalance;
        s.bwImbalance = bd.bwImbalance;
        s.fairnessPenalty = bd.fairnessPenalty;

        return s;
    }

    // -------------------------------------------------------------------------
    // Selection
    // -------------------------------------------------------------------------

    private int tournamentSelect(Integer[] sortedIndices) {
        int best = -1;
        double bestF = Double.MAX_VALUE;
        for (int k = 0; k < config.tournamentSize; k++) {
            int candidate = rng.nextInt(config.populationSize);
            if (fitness[candidate] < bestF) {
                bestF = fitness[candidate];
                best  = candidate;
            }
        }
        return best;
    }

    private Integer[] sortedIndices() {
        Integer[] idx = new Integer[config.populationSize];
        for (int i = 0; i < idx.length; i++) idx[i] = i;
        Arrays.sort(idx, (a, b) -> Double.compare(fitness[a], fitness[b]));
        return idx;
    }

    // -------------------------------------------------------------------------
    // Accessors
    // -------------------------------------------------------------------------

    public double              getBestFitness()  { return bestFitness;    }
    public DecimalEncoder      getBestIndividual(){ return bestIndividual; }
    public List<GenerationStats> getHistory()    { return history;        }
    public List<ShadeGenerationAudit> getShadeAuditHistory() {
        return java.util.Collections.unmodifiableList(shadeAuditHistory);
    }
    public long getObjectiveEvaluationCount() {
        return objectiveEvaluationCount;
    }

    public ShadeArchive        getShade()        { return shade;          }

    private void log(String msg) {
        if (config.verbose) System.out.println("[SAMOGA] " + msg);
    }
}
