package com.samoga.benchmark;

/**
 * Round-Robin and Min-Min schedules that respect VM capacity: a task is only
 * placed on a VM it fits. {@code eligibleVms[task][vm]} says which VMs fit;
 * null means every VM does.
 */
public final class CapacityBaselines {

    private CapacityBaselines() { }

    /** Tasks in order; each goes to the next VM in the cycle that fits it. */
    public static int[] roundRobin(int tasks, int vms, boolean[][] eligibleVms) {
        int[] schedule = new int[tasks];
        int next = 0;
        for (int t = 0; t < tasks; t++) {
            int chosen = -1;
            for (int k = 0; k < vms && chosen < 0; k++) {
                int v = (next + k) % vms;
                if (fits(eligibleVms, t, v)) chosen = v;
            }
            if (chosen < 0) throw new IllegalArgumentException("Task " + t + " fits no VM");
            schedule[t] = chosen;
            next = (chosen + 1) % vms;
        }
        return schedule;
    }

    /** Repeatedly place the task and VM pair with the earliest finish time. */
    public static int[] minMin(long[] lengths, double[] vmMips, boolean[][] eligibleVms) {
        boolean[] placed = new boolean[lengths.length];
        double[] finish = new double[vmMips.length];
        int[] schedule = new int[lengths.length];
        for (int step = 0; step < lengths.length; step++) {
            double earliest = Double.POSITIVE_INFINITY;
            int task = -1, vm = -1;
            for (int t = 0; t < lengths.length; t++) {
                if (placed[t]) continue;
                for (int v = 0; v < vmMips.length; v++) {
                    if (!fits(eligibleVms, t, v)) continue;
                    double done = finish[v] + lengths[t] / vmMips[v];
                    if (done < earliest) { earliest = done; task = t; vm = v; }
                }
            }
            if (task < 0) throw new IllegalArgumentException("A task fits no VM");
            placed[task] = true;
            schedule[task] = vm;
            finish[vm] = earliest;
        }
        return schedule;
    }

    private static boolean fits(boolean[][] eligibleVms, int task, int vm) {
        return eligibleVms == null || eligibleVms[task][vm];
    }
}
