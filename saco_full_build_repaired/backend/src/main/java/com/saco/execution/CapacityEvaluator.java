package com.saco.execution;

import java.util.*;

/**
 * Finite-batch, fixed-duration execution simulation.
 * CPU, RAM, storage and bandwidth are concurrent reservations.
 * Reservations do not change task duration.
 */
public class CapacityEvaluator {

    public static class Task {
        public String id;
        public double arrivalSeconds;
        public double durationSeconds;
        public double cpuCores;
        public double ramMb;
        public double storageMb;
        public double bandwidthMbps;
        public Integer assignedVmIndex;
    }

    public static class Vm {
        public String id;
        public double cpuCores;
        public double ramMb;
        public double storageMb;
        public double bandwidthMbps;
    }

    public static class Request {
        public List<Task> tasks;
        public List<Vm> vms;
    }

    public static class TaskResult {
        public String taskId;
        public String status;
        public String reason;
        public String vmId;
        public Integer vmIndex;
        public double arrivalSeconds;
        public Double startSeconds;
        public Double finishSeconds;
        public Double waitingSeconds;
    }

    public static class Event {
        public double timeSeconds;
        public String type;
        public String taskId;
        public String vmId;
        public Double reservedCpuCores;
        public Double reservedRamMb;
        public Double reservedStorageMb;
        public Double reservedBandwidthMbps;

        public Event(
            double time, String type, String task, String vm,
            Double cpu, Double ram, Double storage, Double bandwidth
        ) {
            timeSeconds = time;
            this.type = type;
            taskId = task;
            vmId = vm;
            reservedCpuCores = cpu;
            reservedRamMb = ram;
            reservedStorageMb = storage;
            reservedBandwidthMbps = bandwidth;
        }
    }

    public static class Result {
        public String model =
            "finite-batch-fixed-duration-reservations-v2-four-resource";
        public String policy = "arrival-order-first-fit-with-bypass";

        public List<TaskResult> tasks = new ArrayList<>();
        public List<Event> events = new ArrayList<>();

        public int completedTasks;
        public int rejectedTasks;
        public int capacityViolations;

        public double lastCompletionSeconds;
        public double meanWaitingSeconds;
        public double p95WaitingSeconds;
        public double maxWaitingSeconds;

        public double reservedCpuUtilization;
        public double reservedRamUtilization;
        public double reservedStorageUtilization;
        public double reservedBandwidthUtilization;
    }

    private static void check(boolean valid, String message) {
        if (!valid) {
            throw new IllegalArgumentException(message);
        }
    }

    private static boolean finite(double value) {
        return Double.isFinite(value);
    }

    private static boolean fits(Task task, Vm vm) {
        return task.cpuCores <= vm.cpuCores
            && task.ramMb <= vm.ramMb
            && task.storageMb <= vm.storageMb
            && task.bandwidthMbps <= vm.bandwidthMbps;
    }

    public static Result evaluate(Request request) {
        check(
            request != null
                && request.tasks != null
                && request.vms != null,
            "tasks and vms are required"
        );

        check(
            request.tasks.size() > 0 && request.tasks.size() <= 1000,
            "Provide 1-1000 tasks"
        );
        check(
            request.vms.size() > 0 && request.vms.size() <= 100,
            "Provide 1-100 VMs"
        );

        int vmCount = request.vms.size();
        Set<String> ids = new HashSet<>();

        double totalCpu = 0;
        double totalRam = 0;
        double totalStorage = 0;
        double totalBandwidth = 0;

        for (Vm vm : request.vms) {
            check(
                vm != null && vm.id != null
                    && !vm.id.isBlank() && ids.add(vm.id),
                "VM IDs must be unique and nonblank"
            );

            check(
                finite(vm.cpuCores) && vm.cpuCores > 0
                    && finite(vm.ramMb) && vm.ramMb > 0
                    && finite(vm.storageMb) && vm.storageMb > 0
                    && finite(vm.bandwidthMbps) && vm.bandwidthMbps > 0,
                "All four VM capacities must be finite and positive"
            );

            totalCpu += vm.cpuCores;
            totalRam += vm.ramMb;
            totalStorage += vm.storageMb;
            totalBandwidth += vm.bandwidthMbps;
        }

        check(
            finite(totalCpu) && finite(totalRam)
                && finite(totalStorage) && finite(totalBandwidth),
            "Capacity sum overflow"
        );

        ids.clear();

        Result result = new Result();
        List<Integer> order = new ArrayList<>();

        for (int i = 0; i < request.tasks.size(); i++) {
            Task task = request.tasks.get(i);

            check(
                task != null && task.id != null
                    && !task.id.isBlank() && ids.add(task.id),
                "Task IDs must be unique and nonblank"
            );

            check(
                finite(task.arrivalSeconds)
                    && task.arrivalSeconds >= 0
                    && finite(task.durationSeconds)
                    && task.durationSeconds > 0,
                "Arrival must be nonnegative; duration positive and finite"
            );

            check(
                finite(task.cpuCores) && task.cpuCores > 0
                    && finite(task.ramMb) && task.ramMb >= 0
                    && finite(task.storageMb) && task.storageMb >= 0
                    && finite(task.bandwidthMbps)
                    && task.bandwidthMbps >= 0,
                "Task resources must be finite and nonnegative; CPU positive"
            );

            check(
                task.assignedVmIndex == null
                    || (task.assignedVmIndex >= 0
                        && task.assignedVmIndex < vmCount),
                "Invalid assigned VM index"
            );

            TaskResult row = new TaskResult();
            row.taskId = task.id;
            row.arrivalSeconds = task.arrivalSeconds;

            boolean eligible = false;

            for (int v = 0; v < vmCount; v++) {
                if ((task.assignedVmIndex == null
                        || task.assignedVmIndex == v)
                    && fits(task, request.vms.get(v))) {
                    eligible = true;
                    break;
                }
            }

            if (eligible) {
                row.status = "PENDING";
                order.add(i);
            } else {
                row.status = "REJECTED";
                row.reason = task.assignedVmIndex == null
                    ? "REQUIREMENTS_EXCEED_ALL_VM_CAPACITIES"
                    : "REQUIREMENTS_EXCEED_ASSIGNED_VM_CAPACITY";
                result.rejectedTasks++;
            }

            result.tasks.add(row);
        }

        order.sort(
            Comparator.comparingDouble(
                (Integer i) -> request.tasks.get(i).arrivalSeconds
            ).thenComparingInt(i -> i)
        );

        double[] cpu = new double[vmCount];
        double[] ram = new double[vmCount];
        double[] storage = new double[vmCount];
        double[] bandwidth = new double[vmCount];

        List<Integer> waiting = new ArrayList<>();
        List<Integer> running = new ArrayList<>();

        int next = 0;
        double now = 0;

        double cpuArea = 0;
        double ramArea = 0;
        double storageArea = 0;
        double bandwidthArea = 0;

        while (next < order.size()
                || !waiting.isEmpty()
                || !running.isEmpty()) {

            // Release resources of completed tasks.
            for (int k = running.size() - 1; k >= 0; k--) {
                int i = running.get(k);
                TaskResult row = result.tasks.get(i);

                if (row.finishSeconds <= now) {
                    Task task = request.tasks.get(i);
                    int v = row.vmIndex;

                    running.remove(k);

                    // Rebuild reservations to limit subtraction drift.
                    cpu[v] = 0;
                    ram[v] = 0;
                    storage[v] = 0;
                    bandwidth[v] = 0;

                    for (int active : running) {
                        if (result.tasks.get(active).vmIndex == v) {
                            Task other = request.tasks.get(active);
                            cpu[v] += other.cpuCores;
                            ram[v] += other.ramMb;
                            storage[v] += other.storageMb;
                            bandwidth[v] += other.bandwidthMbps;
                        }
                    }

                    row.status = "COMPLETE";
                    result.completedTasks++;

                    result.events.add(new Event(
                        now, "FINISH", task.id, row.vmId,
                        cpu[v], ram[v], storage[v], bandwidth[v]
                    ));
                }
            }

            // Add newly arrived tasks to the waiting queue.
            while (next < order.size()
                    && request.tasks.get(order.get(next))
                        .arrivalSeconds <= now) {

                int i = order.get(next++);
                waiting.add(i);

                result.events.add(new Event(
                    now, "ARRIVAL", request.tasks.get(i).id,
                    null, null, null, null, null
                ));
            }

            // Try to start queued tasks, allowing bypass.
            for (int k = 0; k < waiting.size();) {
                int i = waiting.get(k);
                Task task = request.tasks.get(i);
                TaskResult row = result.tasks.get(i);

                int chosen = -1;

                for (int v = 0; v < vmCount; v++) {
                    Vm vm = request.vms.get(v);

                    if ((task.assignedVmIndex == null
                            || task.assignedVmIndex == v)
                        && cpu[v] + task.cpuCores <= vm.cpuCores
                        && ram[v] + task.ramMb <= vm.ramMb
                        && storage[v] + task.storageMb <= vm.storageMb
                        && bandwidth[v] + task.bandwidthMbps
                            <= vm.bandwidthMbps) {

                        chosen = v;
                        break;
                    }
                }

                if (chosen < 0) {
                    row.reason = "WAITING_FOR_RESOURCES";
                    k++;
                    continue;
                }

                double finish = now + task.durationSeconds;

                check(
                    finite(finish) && finish > now,
                    "Completion time overflow or insufficient precision"
                );

                row.vmIndex = chosen;
                row.vmId = request.vms.get(chosen).id;
                row.startSeconds = now;
                row.finishSeconds = finish;
                row.waitingSeconds = now - task.arrivalSeconds;
                row.reason = row.waitingSeconds > 0
                    ? "STARTED_AFTER_RESOURCE_RELEASE"
                    : "STARTED_ON_ARRIVAL";
                row.status = "RUNNING";

                cpu[chosen] += task.cpuCores;
                ram[chosen] += task.ramMb;
                storage[chosen] += task.storageMb;
                bandwidth[chosen] += task.bandwidthMbps;

                running.add(i);
                waiting.remove(k);

                result.lastCompletionSeconds =
                    Math.max(result.lastCompletionSeconds, finish);

                result.events.add(new Event(
                    now, "START", task.id, row.vmId,
                    cpu[chosen], ram[chosen],
                    storage[chosen], bandwidth[chosen]
                ));
            }

            double upcoming = Double.POSITIVE_INFINITY;

            if (next < order.size()) {
                upcoming = request.tasks.get(order.get(next))
                    .arrivalSeconds;
            }

            for (int i : running) {
                upcoming = Math.min(
                    upcoming,
                    result.tasks.get(i).finishSeconds
                );
            }

            if (!finite(upcoming)) {
                check(
                    waiting.isEmpty(),
                    "No future event can unblock queued tasks"
                );
                break;
            }

            check(upcoming > now, "Simulation failed to advance");

            double sumCpu = 0;
            double sumRam = 0;
            double sumStorage = 0;
            double sumBandwidth = 0;

            for (int v = 0; v < vmCount; v++) {
                sumCpu += cpu[v];
                sumRam += ram[v];
                sumStorage += storage[v];
                sumBandwidth += bandwidth[v];
            }

            double elapsed = upcoming - now;

            cpuArea += sumCpu * elapsed;
            ramArea += sumRam * elapsed;
            storageArea += sumStorage * elapsed;
            bandwidthArea += sumBandwidth * elapsed;

            check(
                finite(cpuArea) && finite(ramArea)
                    && finite(storageArea) && finite(bandwidthArea),
                "Resource-time integral overflow"
            );

            now = upcoming;
        }

        List<Double> waits = new ArrayList<>();

        for (TaskResult row : result.tasks) {
            if (row.waitingSeconds != null) {
                waits.add(row.waitingSeconds);
            }
        }

        Collections.sort(waits);

        if (!waits.isEmpty()) {
            double sum = 0;

            for (double wait : waits) {
                sum += wait;
            }

            result.meanWaitingSeconds = sum / waits.size();
            result.maxWaitingSeconds = waits.get(waits.size() - 1);
            result.p95WaitingSeconds =
                waits.get((int) Math.ceil(0.95 * waits.size()) - 1);

            check(
                finite(result.meanWaitingSeconds),
                "Waiting-time sum overflow"
            );
        }

        if (result.lastCompletionSeconds > 0) {
            double makespan = result.lastCompletionSeconds;

            result.reservedCpuUtilization =
                cpuArea / makespan / totalCpu;

            result.reservedRamUtilization =
                ramArea / makespan / totalRam;

            result.reservedStorageUtilization =
                storageArea / makespan / totalStorage;

            result.reservedBandwidthUtilization =
                bandwidthArea / makespan / totalBandwidth;
        }

        return result;
    }
}
