package com.samoga.metrics.evaluators;

import com.samoga.encoder.DecimalEncoder;

/**
 * Makespan: the finish time of the busiest VM.
 *
 *   makespan = max over VMs v of sum(taskLength[t] / vmMips[v]) for tasks t on v
 *
 * Greedy baselines such as Min-Min optimise this alone, so it is reported next
 * to the balance and fairness metrics.
 */
public class MakespanMetric {

    /**
     * Compute the makespan of a schedule.
     *
     * @param schedule   task→VM assignment (chromosome[taskId] = vmId)
     * @param taskLength cloudlet lengths in Million Instructions (MI)
     * @param vmMips     MIPS capacity of each VM
     * @param numVms     number of VMs
     * @return makespan in seconds
     */
    public static double compute(DecimalEncoder schedule,
                                  long[]         taskLength,
                                  double[]        vmMips,
                                  int             numVms) {
        int numTasks = schedule.getNumTasks();
        double[] vmFinishTime = new double[numVms];

        for (int t = 0; t < numTasks; t++) {
            int vm = schedule.getVmForTask(t);
            vmFinishTime[vm] += (double) taskLength[t] / vmMips[vm];
        }

        double makespan = 0;
        for (double ft : vmFinishTime) {
            if (ft > makespan) makespan = ft;
        }
        return makespan;
    }

    /**
     * Compute makespan from a raw int[] chromosome (for baseline algorithms
     * that don't use DecimalEncoder).
     */
    public static double compute(int[]    chromosome,
                                  long[]   taskLength,
                                  double[] vmMips,
                                  int      numVms) {
        double[] vmFinishTime = new double[numVms];
        for (int t = 0; t < chromosome.length; t++) {
            vmFinishTime[chromosome[t]] += (double) taskLength[t] / vmMips[chromosome[t]];
        }
        double makespan = 0;
        for (double ft : vmFinishTime) if (ft > makespan) makespan = ft;
        return makespan;
    }

    /**
     * Theoretical minimum makespan: if all VM capacity were pooled.
     * Used to normalise makespan in the composite fitness function.
     *
     * refMakespan = sum(taskLength) / sum(vmMips)
     */
    public static double referenceMinimum(long[] taskLength, double[] vmMips) {
        double totalMI   = 0; for (long l : taskLength) totalMI += l;
        double totalMips = 0; for (double m : vmMips)   totalMips += m;
        return totalMips == 0 ? 1.0 : (double) totalMI / totalMips;
    }

    /**
     * Normalised makespan = makespan / referenceMinimum.
     * Value ≥ 1.0. Closer to 1.0 = better.
     * This is the form used inside the SAMOGA composite objective.
     */
    public static double normalised(DecimalEncoder schedule,
                                     long[]          taskLength,
                                     double[]         vmMips,
                                     int              numVms) {
        double ms  = compute(schedule, taskLength, vmMips, numVms);
        double ref = referenceMinimum(taskLength, vmMips);
        return ms / Math.max(ref, 1e-9);
    }
}
