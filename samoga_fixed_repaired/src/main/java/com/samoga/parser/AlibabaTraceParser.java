package com.samoga.parser;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Alibaba Cluster Trace 2018 batch-task workload adapter.
 *
 * Trace-derived: CPU cores, normalized memory and elapsed duration.
 * Modeled: MIPS/core, physical memory capacity, storage, bandwidth and MI.
 *
 * Each selected row represents one single-instance task.
 * DAG dependencies are not modeled by this independent-task benchmark.
 */
public final class AlibabaTraceParser {

    public static final double MIPS_PER_CORE = 1000.0;
    public static final double ASSUMED_MACHINE_RAM_MB = 131072.0;

    public static final class TaskSpec {
        public final String taskName;
        public final String jobName;
        public final long sourceRow;
        public final double cpuCores;
        public final double normalizedMemory;
        public final long durationSeconds;
        public final double mips;
        public final double ramMb;
        public final double storageMb;
        public final double bwMbps;
        public final long lengthMI;

        private TaskSpec(
                String taskName, String jobName, long sourceRow,
                double cpuCores, double normalizedMemory, long durationSeconds,
                double mips, double ramMb, double storageMb,
                double bwMbps, long lengthMI) {
            this.taskName = taskName;
            this.jobName = jobName;
            this.sourceRow = sourceRow;
            this.cpuCores = cpuCores;
            this.normalizedMemory = normalizedMemory;
            this.durationSeconds = durationSeconds;
            this.mips = mips;
            this.ramMb = ramMb;
            this.storageMb = storageMb;
            this.bwMbps = bwMbps;
            this.lengthMI = lengthMI;
        }
    }

    private static final class Candidate {
        final long rank;
        final TaskSpec task;

        Candidate(long rank, TaskSpec task) {
            this.rank = rank;
            this.task = task;
        }
    }

    /**
     * Select a reproducible sample using the lowest unsigned hash ranks.
     * The seed controls sampling, independently of the GA's random seed.
     */
    public List<TaskSpec> parse(
            Path file, int maxTasks, long sampleSeed) throws IOException {

        if (maxTasks <= 0) {
            throw new IllegalArgumentException("maxTasks must be positive");
        }

        Comparator<Candidate> order = (a, b) -> {
            int c = Long.compareUnsigned(a.rank, b.rank);
            return c != 0 ? c : Long.compare(a.task.sourceRow, b.task.sourceRow);
        };

        PriorityQueue<Candidate> selected =
                new PriorityQueue<>(maxTasks, order.reversed());

        try (BufferedReader reader =
                     Files.newBufferedReader(file, StandardCharsets.UTF_8)) {

            String line;
            long rowNumber = 0;

            while ((line = reader.readLine()) != null) {
                rowNumber++;

                String[] row = line.split(",", -1);
                if (row.length != 9) continue;

                try {
                    int instances = Integer.parseInt(row[1].trim());
                    long start = Long.parseLong(row[5].trim());
                    long end = Long.parseLong(row[6].trim());
                    double cpu = Double.parseDouble(row[7].trim());
                    double memory = Double.parseDouble(row[8].trim());

                    if (instances != 1
                            || !"Terminated".equals(row[4].trim())
                            || end <= start
                            || !Double.isFinite(cpu)
                            || !Double.isFinite(memory)
                            || cpu <= 0 || cpu > 9600
                            || memory <= 0 || memory > 100) {
                        continue;
                    }

                    long duration = end - start;
                    TaskSpec task = build(
                            row[0], row[2], rowNumber, cpu / 100.0, memory, duration);
                    if (task == null) continue;

                    long rank = mix64(rowNumber ^ sampleSeed);
                    Candidate candidate = new Candidate(rank, task);

                    if (selected.size() < maxTasks) {
                        selected.add(candidate);
                    } else if (order.compare(candidate, selected.peek()) < 0) {
                        selected.poll();
                        selected.add(candidate);
                    }

                } catch (NumberFormatException ignored) {
                    // Skip malformed numeric records.
                }
            }
        }

        List<Candidate> ordered = new ArrayList<>(selected);
        ordered.sort(order);

        List<TaskSpec> result = new ArrayList<>(ordered.size());
        for (Candidate candidate : ordered) {
            result.add(candidate.task);
        }

        if (result.size() < maxTasks) {
            throw new IOException(
                    "Only " + result.size()
                    + " eligible tasks found; requested " + maxTasks);
        }

        return result;
    }

    /**
     * Build a task from trace fields (cores = plan_cpu / 100, plan_mem, duration).
     * Returns null if the estimated length overflows.
     */
    private static TaskSpec build(String taskName, String jobName, long rowNumber,
                                  double cores, double memory, long duration) {
        double mips = cores * MIPS_PER_CORE;
        double ramMb = (memory / 100.0) * ASSUMED_MACHINE_RAM_MB;

        // Deterministic experimental proxies, not trace measurements.
        double storageMb = 500.0 + ramMb * 0.5;
        double bwMbps = 10.0 + cores * 100.0;

        double estimatedMI = mips * duration;
        if (!Double.isFinite(estimatedMI) || estimatedMI > Long.MAX_VALUE) {
            return null;
        }
        long lengthMI = Math.max(1L, Math.round(estimatedMI));

        return new TaskSpec(taskName, jobName, rowNumber,
                cores, memory, duration,
                mips, ramMb, storageMb, bwMbps, lengthMI);
    }

    private static final String CACHE_MAGIC = "# samoga-alibaba-sample v1";

    /**
     * Same result as {@link #parse}, but keeps the selected rows in a small
     * cache file so repeated runs skip the full 800 MB scan. The cache stores
     * only the trace fields (row number, cores, plan_mem, duration);
     * derived values are recomputed with the same code as {@link #parse}. The
     * cache is used only if its header matches the trace file name and size,
     * the task count and the sample seed; otherwise it is rebuilt.
     */
    public List<TaskSpec> parseWithCache(
            Path file, int maxTasks, long sampleSeed, Path cache) throws IOException {
        String header = String.format(java.util.Locale.ROOT,
                "%s file=%s bytes=%d tasks=%d sampleSeed=%d",
                CACHE_MAGIC, file.getFileName(), Files.size(file), maxTasks, sampleSeed);

        if (Files.isRegularFile(cache)) {
            List<String> lines = Files.readAllLines(cache, StandardCharsets.UTF_8);
            if (!lines.isEmpty() && lines.get(0).equals(header)) {
                List<TaskSpec> tasks = new ArrayList<>(maxTasks);
                for (int i = 2; i < lines.size(); i++) {
                    String[] f = lines.get(i).split(",", -1);
                    TaskSpec t = build(f[0], f[1], Long.parseLong(f[2]),
                            Double.parseDouble(f[3]), Double.parseDouble(f[4]),
                            Long.parseLong(f[5]));
                    if (t == null) throw new IOException("Corrupt cache row " + i);
                    tasks.add(t);
                }
                if (tasks.size() == maxTasks) return tasks;
            }
        }

        List<TaskSpec> tasks = parse(file, maxTasks, sampleSeed);
        Path parent = cache.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        Path tmp = cache.resolveSibling(cache.getFileName() + ".tmp");
        try (java.io.BufferedWriter w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
            w.write(header); w.newLine();
            w.write("task_name,job_name,source_row,cpu_cores,plan_mem,duration_s"); w.newLine();
            for (TaskSpec t : tasks) {
                w.write(t.taskName + "," + t.jobName + "," + t.sourceRow + ","
                        + Double.toString(t.cpuCores) + ","
                        + Double.toString(t.normalizedMemory) + "," + t.durationSeconds);
                w.newLine();
            }
        }
        Files.move(tmp, cache, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        return tasks;
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }

    public static double[] extractMips(List<TaskSpec> tasks) {
        return tasks.stream().mapToDouble(t -> t.mips).toArray();
    }

    public static double[] extractRamMb(List<TaskSpec> tasks) {
        return tasks.stream().mapToDouble(t -> t.ramMb).toArray();
    }

    public static double[] extractStorageMb(List<TaskSpec> tasks) {
        return tasks.stream().mapToDouble(t -> t.storageMb).toArray();
    }

    public static double[] extractBwMbps(List<TaskSpec> tasks) {
        return tasks.stream().mapToDouble(t -> t.bwMbps).toArray();
    }

    public static long[] extractLengthsMI(List<TaskSpec> tasks) {
        return tasks.stream().mapToLong(t -> t.lengthMI).toArray();
    }
}
