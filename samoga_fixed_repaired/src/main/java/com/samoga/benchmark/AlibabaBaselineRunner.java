package com.samoga.benchmark;

import com.samoga.encoder.DecimalEncoder;
import com.samoga.engine.MultiResourceObjective;
import com.samoga.parser.AlibabaTraceParser;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;

public final class AlibabaBaselineRunner {

    private AlibabaBaselineRunner() {}

    public static void main(String[] args) throws Exception {
        if (args.length != 4) {
            throw new IllegalArgumentException(
                "Usage: batch_task.csv taskCount vmCount output.csv");
        }

        Path dataset = Path.of(args[0]);
        int taskCount = Integer.parseInt(args[1]);
        int vmCount = Integer.parseInt(args[2]);
        Path output = Path.of(args[3]);

        if (taskCount <= 0 || vmCount <= 0) {
            throw new IllegalArgumentException(
                "Task and VM counts must be positive");
        }

        if (Files.exists(output)) {
            throw new IllegalArgumentException(
                "Refusing to overwrite existing output: " + output);
        }

        AlibabaTraceParser parser = new AlibabaTraceParser();
        List<AlibabaTraceParser.TaskSpec> tasks =
            parser.parse(dataset, taskCount, 2026L);

        long[] lengths = AlibabaTraceParser.extractLengthsMI(tasks);
        double[] taskMips = AlibabaTraceParser.extractMips(tasks);
        double[] ram = AlibabaTraceParser.extractRamMb(tasks);
        double[] storage = AlibabaTraceParser.extractStorageMb(tasks);
        double[] bandwidth = AlibabaTraceParser.extractBwMbps(tasks);

        double[] vmMips = new double[vmCount];
        Random random = new Random(99);

        for (int i = 0; i < vmCount; i++) {
            double tier = random.nextDouble();
            vmMips[i] = tier < 0.5 ? 1000.0
                : tier < 0.8 ? 2000.0 : 4000.0;
        }

        MultiResourceObjective objective =
            new MultiResourceObjective(taskCount, vmCount)
                .setTaskMips(taskMips)
                .setTaskRamMb(ram)
                .setTaskStorageMb(storage)
                .setTaskBwMbps(bandwidth)
                .setTaskLength(lengths)
                .setVmMips(vmMips)
                .setVmRamMb(fill(vmCount, 32768.0))
                .setVmStorageMb(fill(vmCount, 1000000.0))
                .setVmBwMbps(fill(vmCount, 10000.0))
                .setWeights(0.40, 0.20, 0.15, 0.15, 0.10);

        Map<String, int[]> schedules = new LinkedHashMap<>();

        int[] roundRobin = new int[taskCount];
        for (int t = 0; t < taskCount; t++) {
            roundRobin[t] = t % vmCount;
        }

        schedules.put("round_robin", roundRobin);
        schedules.put("mct",
            CanonicalBenchmark.greedy(lengths, vmMips, false));
        schedules.put("sjf_mct",
            CanonicalBenchmark.greedy(lengths, vmMips, true));

        if (taskCount <= 2000) {
            schedules.put("min_min",
                CanonicalBenchmark.minMin(lengths, vmMips));
        }

        StringBuilder csv = new StringBuilder();
        csv.append(
            "algorithm,tasks,vms,fitness,makespan,"
            + "ram_cv,storage_cv,bandwidth_cv,"
            + "fairness_penalty,rsi\n"
        );

        for (Map.Entry<String, int[]> entry :
                schedules.entrySet()) {

            DecimalEncoder schedule =
                new DecimalEncoder(taskCount, vmCount);

            int[] assignment = entry.getValue();

            for (int t = 0; t < taskCount; t++) {
                schedule.forceAssign(t, assignment[t]);
            }

            MultiResourceObjective.ObjectiveBreakdown bd =
                objective.evaluateDetailed(schedule);

            double rsi = objective.stability(
                schedule, 0.10, 30, 2024L).rsi;

            csv.append(String.format(Locale.ROOT,
                "%s,%d,%d,%.10f,%.10f,%.10f,"
                + "%.10f,%.10f,%.10f,%.10f%n",
                entry.getKey(), taskCount, vmCount,
                bd.composite, bd.makespan,
                bd.ramImbalance, bd.storageImbalance,
                bd.bwImbalance, bd.fairnessPenalty, rsi
            ));

            System.out.printf(Locale.ROOT,
                "%-14s fitness=%.8f makespan=%.6f%n",
                entry.getKey(), bd.composite, bd.makespan);
        }

        Path parent = output.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }

        Files.writeString(
            output, csv.toString(),
            StandardCharsets.UTF_8,
            java.nio.file.StandardOpenOption.CREATE_NEW
        );

        System.out.println("Saved: " + output);
    }

    private static double[] fill(int n, double value) {
        double[] values = new double[n];
        java.util.Arrays.fill(values, value);
        return values;
    }
}
