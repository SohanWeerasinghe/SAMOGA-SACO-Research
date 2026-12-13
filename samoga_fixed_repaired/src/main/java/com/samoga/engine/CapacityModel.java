package com.samoga.engine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Four-resource capacity model for the GA experiments: VM fleets and the
 * task-to-VM eligibility rule.
 *
 * <h2>Feasibility rule</h2>
 * A task may run on a VM only if the VM has at least the task's demand in all
 * four resources: CPU cores, RAM, storage and bandwidth. This is the same
 * per-task rule as SACO's {@code CapacitySupport.eligibility()}. The GA engine
 * enforces it by <em>repair</em>: any gene that points at an ineligible VM is
 * reassigned to a random eligible VM before evaluation (see
 * {@code SamogaEngine.Config.eligibleVms}), so every evaluated schedule is
 * feasible and no penalty weight has to be tuned.
 *
 * <p>The experiment model runs the tasks of a VM one after another (makespan is
 * the sum of task lengths over VM MIPS), so at most one task holds a VM's
 * resources at a time and per-task fit is the complete capacity condition. The
 * cumulative RAM/storage/bandwidth assigned to a VM is therefore a balance
 * objective, not a capacity limit. (SACO additionally checks concurrent
 * reservations over arrival times; the GA model has no arrival times.)
 *
 * <h2>Heterogeneous fleet</h2>
 * VM types follow the existing MIPS tiers (drawn with {@code Random(99)}, so VM
 * speeds and the makespan reference are unchanged from earlier experiments).
 * Cores equal MIPS / 1000, matching the Alibaba parser's 1000 MIPS per core.
 * RAM is 2 GiB per core, storage 25 GiB per core and bandwidth 500 Mbps per
 * core, in proportion to core count as in cloud instance families.
 */
public final class CapacityModel {

    public static final double MIPS_PER_CORE = 1000.0;

    /** One VM type of the heterogeneous fleet. */
    public static final class VmType {
        public final String name;
        public final double mips, cores, ramMb, storageMb, bwMbps;

        VmType(String name, double mips, double cores, double ramMb,
               double storageMb, double bwMbps) {
            this.name = name; this.mips = mips; this.cores = cores;
            this.ramMb = ramMb; this.storageMb = storageMb; this.bwMbps = bwMbps;
        }
    }

    public static final VmType STANDARD =
            new VmType("standard", 1000, 1, 2_048, 25_600, 500);
    public static final VmType HIGH_CPU =
            new VmType("high-cpu", 2000, 2, 4_096, 51_200, 1_000);
    public static final VmType COMPUTE_OPTIMIZED =
            new VmType("compute-optimized", 4000, 4, 8_192, 102_400, 2_000);

    /** A fleet of VMs: one entry per VM. */
    public static final class Fleet {
        public final String profile;
        public final String[] typeNames;
        public final double[] mips, cores, ramMb, storageMb, bwMbps;

        Fleet(String profile, int n) {
            this.profile = profile;
            typeNames = new String[n];
            mips = new double[n]; cores = new double[n]; ramMb = new double[n];
            storageMb = new double[n]; bwMbps = new double[n];
        }

        public int size() { return mips.length; }

        public String describe() {
            StringBuilder sb = new StringBuilder();
            for (int v = 0; v < size(); v++) {
                sb.append(String.format(Locale.ROOT,
                        "  VM %d: %-17s MIPS=%.0f cores=%.0f RAM=%.0f MB storage=%.0f MB bw=%.0f Mbps%n",
                        v, typeNames[v], mips[v], cores[v], ramMb[v], storageMb[v], bwMbps[v]));
            }
            return sb.toString();
        }
    }

    private CapacityModel() { }

    /** Heterogeneous fleet: tier draw identical to the earlier VM MIPS draw. */
    public static Fleet heterogeneousFleet(int n) {
        Fleet f = new Fleet("heterogeneous", n);
        Random rng = new Random(99);
        for (int v = 0; v < n; v++) {
            double tier = rng.nextDouble();
            VmType t = tier < 0.5 ? STANDARD : tier < 0.8 ? HIGH_CPU : COMPUTE_OPTIMIZED;
            f.typeNames[v] = t.name;
            f.mips[v] = t.mips; f.cores[v] = t.cores; f.ramMb[v] = t.ramMb;
            f.storageMb[v] = t.storageMb; f.bwMbps[v] = t.bwMbps;
        }
        return f;
    }

    /**
     * Legacy fleet used by the earlier experiments: heterogeneous MIPS, but every
     * VM has 32 GB RAM, 1 TB storage and 10 Gbps, and no core limit.
     */
    public static Fleet legacyFleet(int n) {
        Fleet f = heterogeneousFleet(n);
        Fleet legacy = new Fleet("legacy", n);
        for (int v = 0; v < n; v++) {
            legacy.typeNames[v] = "legacy";
            legacy.mips[v] = f.mips[v];
            legacy.cores[v] = Double.POSITIVE_INFINITY;
            legacy.ramMb[v] = 32_768;
            legacy.storageMb[v] = 1_000_000;
            legacy.bwMbps[v] = 10_000;
        }
        return legacy;
    }

    /**
     * Per-task eligibility on all four resources (same rule as SACO).
     *
     * @throws IllegalArgumentException naming tasks that fit on no VM
     */
    public static boolean[][] eligibility(
            double[] taskCores, double[] taskRamMb, double[] taskStorageMb,
            double[] taskBwMbps, Fleet fleet) {
        int n = taskCores.length;
        if (taskRamMb.length != n || taskStorageMb.length != n || taskBwMbps.length != n)
            throw new IllegalArgumentException("Task demand arrays must have equal length");
        boolean[][] allowed = new boolean[n][fleet.size()];
        List<Integer> impossible = new ArrayList<>();
        for (int t = 0; t < n; t++) {
            boolean any = false;
            for (int v = 0; v < fleet.size(); v++) {
                allowed[t][v] = fits(taskCores[t], taskRamMb[t], taskStorageMb[t],
                        taskBwMbps[t], fleet, v);
                any |= allowed[t][v];
            }
            if (!any) impossible.add(t);
        }
        if (!impossible.isEmpty()) {
            List<Integer> shown = impossible.subList(0, Math.min(10, impossible.size()));
            throw new IllegalArgumentException(String.format(Locale.ROOT,
                    "INFEASIBLE: %d task(s) fit on no VM (CPU/RAM/storage/bandwidth), "
                            + "e.g. task indices %s", impossible.size(), shown));
        }
        return allowed;
    }

    public static boolean fits(double cores, double ramMb, double storageMb,
                               double bwMbps, Fleet fleet, int v) {
        return cores <= fleet.cores[v]
                && ramMb <= fleet.ramMb[v]
                && storageMb <= fleet.storageMb[v]
                && bwMbps <= fleet.bwMbps[v];
    }

    /** Count of schedule genes that violate any capacity (should be zero). */
    public static int violations(int[] schedule, boolean[][] allowed) {
        int bad = 0;
        for (int t = 0; t < schedule.length; t++) if (!allowed[t][schedule[t]]) bad++;
        return bad;
    }

    /**
     * Human-readable summary: how many tasks each resource excludes from at
     * least one VM, and the share of task-VM pairs that are allowed.
     */
    public static String summary(double[] taskCores, double[] taskRamMb,
                                 double[] taskStorageMb, double[] taskBwMbps,
                                 Fleet fleet, boolean[][] allowed) {
        int n = taskCores.length, m = fleet.size();
        int[] restrictedBy = new int[4];
        int restricted = 0;
        long pairs = 0;
        for (int t = 0; t < n; t++) {
            boolean[] by = new boolean[4];
            boolean any = false;
            for (int v = 0; v < m; v++) {
                if (allowed[t][v]) pairs++;
                if (taskCores[t] > fleet.cores[v]) by[0] = true;
                if (taskRamMb[t] > fleet.ramMb[v]) by[1] = true;
                if (taskStorageMb[t] > fleet.storageMb[v]) by[2] = true;
                if (taskBwMbps[t] > fleet.bwMbps[v]) by[3] = true;
                if (!allowed[t][v]) any = true;
            }
            for (int r = 0; r < 4; r++) if (by[r]) restrictedBy[r]++;
            if (any) restricted++;
        }
        return String.format(Locale.ROOT,
                "Capacity: %d of %d tasks cannot use every VM "
                        + "(excluded by CPU=%d, RAM=%d, storage=%d, bandwidth=%d); "
                        + "%.1f%% of task-VM pairs allowed",
                restricted, n, restrictedBy[0], restrictedBy[1], restrictedBy[2],
                restrictedBy[3], 100.0 * pairs / ((double) n * m));
    }
}
