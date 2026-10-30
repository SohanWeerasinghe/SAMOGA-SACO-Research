package com.saco.execution;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class CapacityFourResourceTest {

    private CapacityEvaluator.Vm vm() {
        var vm = new CapacityEvaluator.Vm();
        vm.id = "vm0";
        vm.cpuCores = 4;
        vm.ramMb = 8192;
        vm.storageMb = 100;
        vm.bandwidthMbps = 50;
        return vm;
    }

    private CapacityEvaluator.Task task(
        String id, double storage, double bandwidth, double duration
    ) {
        var task = new CapacityEvaluator.Task();
        task.id = id;
        task.arrivalSeconds = 0;
        task.durationSeconds = duration;
        task.cpuCores = 1;
        task.ramMb = 1024;
        task.storageMb = storage;
        task.bandwidthMbps = bandwidth;
        task.assignedVmIndex = 0;
        return task;
    }

    private CapacityEvaluator.Result evaluate(
        CapacityEvaluator.Task... tasks
    ) {
        var request = new CapacityEvaluator.Request();
        request.vms = List.of(vm());
        request.tasks = Arrays.asList(tasks);
        return CapacityEvaluator.evaluate(request);
    }

    @Test
    void rejectsStorageOverload() {
        var result = evaluate(task("t1", 101, 10, 5));

        assertEquals(1, result.rejectedTasks);
        assertEquals("REJECTED", result.tasks.get(0).status);
        assertEquals(0, result.completedTasks);
    }

    @Test
    void rejectsBandwidthOverload() {
        var result = evaluate(task("t1", 10, 51, 5));

        assertEquals(1, result.rejectedTasks);
        assertEquals("REJECTED", result.tasks.get(0).status);
    }

    @Test
    void waitsForBandwidthAndReleasesReservation() {
        var result = evaluate(
            task("t1", 20, 40, 5),
            task("t2", 20, 40, 3)
        );

        assertEquals(2, result.completedTasks);
        assertEquals(0, result.rejectedTasks);
        assertEquals(0, result.capacityViolations);

        assertEquals(0.0, result.tasks.get(0).startSeconds, 1e-9);
        assertEquals(5.0, result.tasks.get(1).startSeconds, 1e-9);
        assertEquals(5.0, result.tasks.get(1).waitingSeconds, 1e-9);
        assertEquals(8.0, result.lastCompletionSeconds, 1e-9);

        assertTrue(result.events.stream().anyMatch(
            e -> "FINISH".equals(e.type)
                && "t1".equals(e.taskId)
                && e.reservedBandwidthMbps == 0.0
        ));
    }

    @Test
    void reportsFourResourceUtilization() {
        var result = evaluate(task("t1", 50, 25, 10));

        assertEquals(0.25, result.reservedCpuUtilization, 1e-9);
        assertEquals(0.125, result.reservedRamUtilization, 1e-9);
        assertEquals(0.5, result.reservedStorageUtilization, 1e-9);
        assertEquals(0.5, result.reservedBandwidthUtilization, 1e-9);
    }

    @Test
    void allowsConcurrentTasksWhenAllResourcesFit() {
        var result = evaluate(
            task("t1", 40, 20, 5),
            task("t2", 40, 20, 3)
        );

        assertEquals(2, result.completedTasks);
        assertEquals(0.0, result.tasks.get(0).startSeconds, 1e-9);
        assertEquals(0.0, result.tasks.get(1).startSeconds, 1e-9);
        assertEquals(0, result.capacityViolations);
    }
}
