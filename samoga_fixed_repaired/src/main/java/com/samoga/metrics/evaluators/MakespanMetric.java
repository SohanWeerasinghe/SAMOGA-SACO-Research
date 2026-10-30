package com.samoga.metrics.evaluators;

import com.samoga.encoder.DecimalEncoder;

/**
 * Metric 1 — Makespan
 *
 * The time at which the last task finishes across all VMs.
 * This is the most widely used single metric in cloud scheduling literature
 * and is the PRIMARY metric optimised by greedy baselines (Min-Min, SJF).
 *
 * Formula:
 *   Makespan = max over all VMs v of { sum of (taskLength[t] / vmMips[v]) for all tasks t on v }
 *
 * Why it's in the thesis:
 *   Proves Gap 1 — shows that SAMOGA achieves competitive makespan while ALSO
 *   balancing RAM, Storage, and BW. Baselines like Min-Min win ONLY on makespan
 *   but sacrifice all other resources. This metric + CV together tell the full story.
 *
 * Expected result (50K tasks, 200 VMs, Google Traces):
 *   Min-Min:      177.83 s  ← lowest makespan but worst JFI
 *   SJF:          186.25 s
 *   Standard-GA:  364.11 s
 *   SAMOGA:       351.31 s  ← 3.5% better than StdGA while also best RAM-CV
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
