package com.saco.execution;

import org.junit.jupiter.api.Test;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class IndependentReservationAuditTest {

    private static final double EPS = 1e-9;

    private CapacityEvaluator.Vm vm(
            String id, double cpu, double ram,
            double storage, double bandwidth) {

        var v = new CapacityEvaluator.Vm();
        v.id = id;
        v.cpuCores = cpu;
        v.ramMb = ram;
        v.storageMb = storage;
        v.bandwidthMbps = bandwidth;
        return v;
    }

    private CapacityEvaluator.Task task(
            String id, int vmIndex, double arrival,
            double duration, double cpu, double ram,
            double storage, double bandwidth) {

        var t = new CapacityEvaluator.Task();
        t.id = id;
        t.assignedVmIndex = vmIndex;
        t.arrivalSeconds = arrival;
        t.durationSeconds = duration;
        t.cpuCores = cpu;
        t.ramMb = ram;
        t.storageMb = storage;
        t.bandwidthMbps = bandwidth;
        return t;
    }

    private CapacityEvaluator.Request request() {
        var r = new CapacityEvaluator.Request();

        r.vms = List.of(
            vm("vm0", 4, 8192, 100, 50),
            vm("vm1", 2, 4096, 60, 30)
        );

        r.tasks = List.of(
            task("t0", 0, 0, 5, 2, 2048, 60, 35),
            task("t1", 0, 0, 3, 2, 2048, 60, 35),
            task("t2", 1, 1, 4, 1, 1024, 20, 10)
        );

        return r;
    }

    private void audit(
            CapacityEvaluator.Request request,
            CapacityEvaluator.Result result) {

        Map<String, CapacityEvaluator.Vm> vms = new HashMap<>();
        Map<String, CapacityEvaluator.Task> tasks = new HashMap<>();

        for (var vm : request.vms) {
            assertNull(vms.put(vm.id, vm), "Duplicate VM ID");
        }

        for (var task : request.tasks) {
            assertNull(tasks.put(task.id, task), "Duplicate task ID");
        }

        Map<String, double[]> usage = new HashMap<>();
        Map<String, Set<String>> running = new HashMap<>();

        for (var vm : request.vms) {
            usage.put(vm.id, new double[4]);
            running.put(vm.id, new HashSet<>());
        }

        Map<String, Integer> starts = new HashMap<>();
        Map<String, Integer> finishes = new HashMap<>();

        double previousTime = Double.NEGATIVE_INFINITY;

        for (var event : result.events) {
            assertTrue(Double.isFinite(event.timeSeconds));
            assertTrue(event.timeSeconds >= previousTime,
                "Events are not chronologically ordered");

            previousTime = event.timeSeconds;

            if (!"START".equals(event.type)
                    && !"FINISH".equals(event.type)) {
                continue;
            }

            var task = tasks.get(event.taskId);
            assertNotNull(task, "Unknown task in event");

            assertNotNull(event.vmId, "Missing VM ID");
            var vm = vms.get(event.vmId);
            assertNotNull(vm, "Unknown VM in event");

            assertEquals(
                request.vms.get(task.assignedVmIndex).id,
                event.vmId,
                "Task started or finished on incorrect VM"
            );

            double[] used = usage.get(event.vmId);
            Set<String> active = running.get(event.vmId);

            if ("START".equals(event.type)) {
                assertTrue(active.add(task.id),
                    "Task started while already running");

                starts.merge(task.id, 1, Integer::sum);

                assertEquals(1, starts.get(task.id));
                assertTrue(event.timeSeconds + EPS >= task.arrivalSeconds,
                    "Task started before arrival");

                used[0] += task.cpuCores;
                used[1] += task.ramMb;
                used[2] += task.storageMb;
                used[3] += task.bandwidthMbps;

            } else {
                assertTrue(active.remove(task.id),
                    "Task finished without being active");

                finishes.merge(task.id, 1, Integer::sum);

                assertEquals(1, finishes.get(task.id));

                used[0] -= task.cpuCores;
                used[1] -= task.ramMb;
                used[2] -= task.storageMb;
                used[3] -= task.bandwidthMbps;
            }

            double[] limits = {
                vm.cpuCores,
                vm.ramMb,
                vm.storageMb,
                vm.bandwidthMbps
            };

            String[] names = {
                "CPU", "RAM", "Storage", "Bandwidth"
            };

            for (int i = 0; i < 4; i++) {
                assertTrue(used[i] >= -EPS,
                    names[i] + " reservation became negative");

                assertTrue(used[i] <= limits[i] + EPS,
                    names[i] + " capacity exceeded on " + vm.id);
            }

            // Independently reconstruct the reservations
            // reported by each START/FINISH event.
            assertNotNull(event.reservedCpuCores);
            assertNotNull(event.reservedRamMb);
            assertNotNull(event.reservedStorageMb);
            assertNotNull(event.reservedBandwidthMbps);

            assertEquals(used[0], event.reservedCpuCores, EPS);
            assertEquals(used[1], event.reservedRamMb, EPS);
            assertEquals(used[2], event.reservedStorageMb, EPS);
            assertEquals(used[3], event.reservedBandwidthMbps, EPS);
        }

        for (var vm : request.vms) {
            assertTrue(running.get(vm.id).isEmpty(),
                "Resources still reserved on " + vm.id);

            for (double value : usage.get(vm.id)) {
                assertEquals(0.0, value, EPS);
            }
        }

        long completed = result.tasks.stream()
            .filter(t -> "COMPLETE".equals(t.status))
            .count();

        assertEquals(completed, starts.size());
        assertEquals(completed, finishes.size());

        for (var entry : starts.entrySet()) {
            assertEquals(1, entry.getValue());
            assertEquals(1, finishes.getOrDefault(entry.getKey(), 0));
        }
    }

    @Test
    void independentlyAuditsFourResourceExecution() {
        var input = request();
        var result = CapacityEvaluator.evaluate(input);

        assertEquals(3, result.completedTasks);
        assertEquals(0, result.rejectedTasks);

        audit(input, result);
    }

    @Test
    void auditDetectsTamperedBandwidthReservation() {
        var input = request();
        var result = CapacityEvaluator.evaluate(input);

        var start = result.events.stream()
            .filter(e -> "START".equals(e.type))
            .findFirst()
            .orElseThrow();

        start.reservedBandwidthMbps += 5;

        assertThrows(
            AssertionError.class,
            () -> audit(input, result)
        );
    }

    @Test
    void auditDetectsTamperedStorageReservation() {
        var input = request();
        var result = CapacityEvaluator.evaluate(input);

        var start = result.events.stream()
            .filter(e -> "START".equals(e.type))
            .findFirst()
            .orElseThrow();

        start.reservedStorageMb += 10;

        assertThrows(
            AssertionError.class,
            () -> audit(input, result)
        );
    }
}
