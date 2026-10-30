package com.saco.execution;

import com.saco.model.Models.*;
import java.util.*;

public class CapacitySupport {

    public static CapacityEvaluator.Request execution(
        OptimizeRequest req,
        int[] assignments
    ) {
        if (req == null || req.tasks == null || req.vms == null) {
            throw new IllegalArgumentException("tasks and vms required");
        }

        if (assignments != null && assignments.length != req.tasks.size()) {
            throw new IllegalArgumentException(
                "Assignment count must match task count"
            );
        }

        CapacityEvaluator.Request result =
            new CapacityEvaluator.Request();

        result.tasks = new ArrayList<>();
        result.vms = new ArrayList<>();

        for (VmPayload source : req.vms) {
            if (source == null
                    || source.cpuCores == null
                    || !Double.isFinite(source.mips)
                    || source.mips <= 0) {
                throw new IllegalArgumentException(
                    "Every VM needs explicit cpuCores and positive mips"
                );
            }

            CapacityEvaluator.Vm vm = new CapacityEvaluator.Vm();

            vm.id = source.id;
            vm.cpuCores = source.cpuCores;
            vm.ramMb = source.ramMb;
            vm.storageMb = source.storageMb;
            vm.bandwidthMbps = source.bandwidthMbps;

            result.vms.add(vm);
        }

        for (int i = 0; i < req.tasks.size(); i++) {
            TaskPayload source = req.tasks.get(i);

            if (source == null
                    || source.cpuCores == null
                    || source.lengthMI <= 0) {
                throw new IllegalArgumentException(
                    "Every task needs explicit cpuCores and positive lengthMI"
                );
            }

            CapacityEvaluator.Task task = new CapacityEvaluator.Task();

            task.id = source.id;
            task.cpuCores = source.cpuCores;
            task.ramMb = source.ramMb;
            task.storageMb = source.storageMb;
            task.bandwidthMbps = source.bandwidthMbps;
            task.arrivalSeconds = source.arrivalSeconds;

            if (assignments == null) {
                task.durationSeconds = 1;
            } else {
                int vmIndex = assignments[i];

                if (vmIndex < 0 || vmIndex >= req.vms.size()) {
                    throw new IllegalArgumentException(
                        "Invalid assigned VM index for task " + task.id
                    );
                }

                task.assignedVmIndex = vmIndex;

                task.durationSeconds =
                    (double) source.lengthMI
                    / req.vms.get(vmIndex).mips;
            }

            result.tasks.add(task);
        }

        return result;
    }

    public static boolean[][] eligibility(OptimizeRequest req) {
        CapacityEvaluator.Request input = execution(req, null);

        CapacityEvaluator.Result checked =
            CapacityEvaluator.evaluate(input);

        List<String> impossible = new ArrayList<>();

        for (CapacityEvaluator.TaskResult task : checked.tasks) {
            if ("REJECTED".equals(task.status)) {
                impossible.add(task.taskId);
            }
        }

        if (!impossible.isEmpty()) {
            throw new IllegalArgumentException(
                "INFEASIBLE: no VM meets CPU/RAM/storage/bandwidth "
                + "requirements for tasks " + impossible
            );
        }

        boolean[][] allowed =
            new boolean[input.tasks.size()][input.vms.size()];

        for (int t = 0; t < input.tasks.size(); t++) {
            CapacityEvaluator.Task task = input.tasks.get(t);

            for (int v = 0; v < input.vms.size(); v++) {
                CapacityEvaluator.Vm vm = input.vms.get(v);

                allowed[t][v] =
                    task.cpuCores <= vm.cpuCores
                    && task.ramMb <= vm.ramMb
                    && task.storageMb <= vm.storageMb
                    && task.bandwidthMbps <= vm.bandwidthMbps;
            }
        }

        return allowed;
    }
}
