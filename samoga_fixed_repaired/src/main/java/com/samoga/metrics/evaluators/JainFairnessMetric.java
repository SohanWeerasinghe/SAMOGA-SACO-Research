package com.samoga.metrics.evaluators;

import com.samoga.encoder.DecimalEncoder;

/**
 * Jain's fairness index (Jain et al., 1984):
 *
 *   JFI = (sum x_i)^2 / (n * sum x_i^2)
 *
 * where x_i is the work on VM i and n is the number of VMs. 1.0 means every VM
 * has the same work; 1/n means everything is on one VM.
 *
 * Two variants:
 *   (a) task count: x_i = number of tasks on VM i
 *   (b) load:       x_i = sum of task lengths / MIPS on VM i
 *
 * The objective uses (1 - JFI) of the task counts as its fairness penalty.
 */
public class JainFairnessMetric {

    /**
     * Compute JFI based on TASK COUNT per VM.
     *
     * @param schedule task→VM assignment
     * @param numVms   total number of VMs
     * @return JFI in (0, 1] - higher is fairer
     */
    public static double computeByTaskCount(DecimalEncoder schedule, int numVms) {
        int numTasks = schedule.getNumTasks();
        double[] tasksPerVm = new double[numVms];
        int[] chrom = schedule.getChromosome();
        for (int vm : chrom) tasksPerVm[vm]++;
        return jainFormula(tasksPerVm);
    }

    /**
     * Compute JFI based on FINISH TIME per VM (load-weighted fairness).
     * More meaningful than task count when tasks have heterogeneous lengths.
     *
     * @param schedule   task→VM assignment
     * @param taskLength task lengths in MI
     * @param vmMips     VM MIPS capacities
     * @param numVms     number of VMs
     * @return JFI in (0, 1] - higher is fairer
     */
    public static double computeByLoad(DecimalEncoder schedule,
                                        long[]          taskLength,
                                        double[]         vmMips,
                                        int              numVms) {
        int numTasks = schedule.getNumTasks();
        double[] vmLoad = new double[numVms];
        for (int t = 0; t < numTasks; t++) {
            int vm = schedule.getVmForTask(t);
            vmLoad[vm] += (double) taskLength[t] / vmMips[vm];
        }
        return jainFormula(vmLoad);
    }

    /**
     * Compute JFI from a raw int[] chromosome (for baselines).
     */
    public static double computeByTaskCount(int[] chromosome, int numVms) {
        double[] tasksPerVm = new double[numVms];
        for (int vm : chromosome) tasksPerVm[vm]++;
        return jainFormula(tasksPerVm);
    }

    public static double computeByLoad(int[]    chromosome,
                                        long[]   taskLength,
                                        double[] vmMips,
                                        int      numVms) {
        double[] vmLoad = new double[numVms];
        for (int t = 0; t < chromosome.length; t++) {
            vmLoad[chromosome[t]] += (double) taskLength[t] / vmMips[chromosome[t]];
        }
        return jainFormula(vmLoad);
    }

    /**
     * The Jain formula: (Σx)² / (n × Σx²)
     */
    public static double jainFormula(double[] x) {
        if (x == null || x.length == 0) return 1.0;
        double sumX  = 0, sumX2 = 0;
        for (double v : x) { sumX += v; sumX2 += v * v; }
        if (sumX2 == 0) return 1.0;  // all zeros = perfectly balanced at zero
        return (sumX * sumX) / ((double) x.length * sumX2);
    }

    /**
     * Fairness penalty used inside the SAMOGA objective function.
     *   penalty = 1 - JFI
     *   penalty = 0.0  → perfectly fair
     *   penalty → 1.0  → all tasks on one VM
     */
    public static double fairnessPenalty(DecimalEncoder schedule, int numVms) {
        return 1.0 - computeByTaskCount(schedule, numVms);
    }
}
