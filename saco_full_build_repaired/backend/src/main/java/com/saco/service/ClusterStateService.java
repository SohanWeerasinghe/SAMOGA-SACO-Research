package com.saco.service;

import com.saco.model.Models.*;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Manages live cluster node registry and task queue.
 * In production, this is backed by a database or Redis.
 * Here it uses in-memory maps for simplicity.
 */
@Service
public class ClusterStateService {

    private final Map<String, NodeRegistration> nodes   = new ConcurrentHashMap<>();
    private final List<TaskPayload>             taskQueue = new CopyOnWriteArrayList<>();

    // ─── Node registry ────────────────────────────────────────────────────────

    public void registerNode(NodeRegistration node) {
        nodes.put(node.nodeId, node);
    }

    public Collection<NodeRegistration> getAllNodes() {
        return nodes.values();
    }

    public ClusterState getCurrentState() {
        ClusterState state = new ClusterState();
        state.totalNodes = nodes.size();
        state.totalTasks = taskQueue.size();
        state.nodes      = new ArrayList<>();

        double totalCpu = 0, totalRam = 0;
        for (NodeRegistration n : nodes.values()) {
            ClusterState.NodeMetrics m = new ClusterState.NodeMetrics();
            m.nodeId      = n.nodeId;
            m.cpuUtil     = n.currentCpuUtil;
            m.ramUtil     = n.currentRamUtil;
            m.storageUtil = 0.3;
            m.bwUtil      = 0.2;
            m.taskCount   = 0;
            state.nodes.add(m);
            totalCpu += n.currentCpuUtil;
            totalRam += n.currentRamUtil;
        }

        state.avgCpuUtil = nodes.isEmpty() ? 0 : totalCpu / nodes.size();
        state.avgRamUtil = nodes.isEmpty() ? 0 : totalRam / nodes.size();
        state.jfi        = computeJFI(state.nodes);
        return state;
    }

    // ─── Task queue ───────────────────────────────────────────────────────────

    public int enqueueTasks(List<TaskPayload> tasks) {
        taskQueue.addAll(tasks);
        return tasks.size();
    }

    public List<TaskPayload> drainQueue() {
        List<TaskPayload> drained = new ArrayList<>(taskQueue);
        taskQueue.clear();
        return drained;
    }

    /**
     * Build an OptimizeRequest from current queued tasks + registered nodes.
     * Called by POST /api/v1/cluster/optimize-now.
     */
    public OptimizeRequest buildOptimizeRequest() {
        List<TaskPayload> tasks = drainQueue();
        if (tasks.isEmpty()) return null;

        OptimizeRequest req = new OptimizeRequest();
        req.tasks = tasks;
        req.vms   = new ArrayList<>();

        // If no nodes registered, create synthetic VMs
        if (nodes.isEmpty()) {
            for (int i = 0; i < 10; i++) {
                VmPayload vm = new VmPayload();
                vm.id              = "synthetic-vm-" + i;
                vm.mips            = 2000;
                vm.ramMb           = 32768;
                vm.storageMb       = 1_000_000;
                vm.bandwidthMbps   = 10_000;
                req.vms.add(vm);
            }
        } else {
            for (NodeRegistration node : nodes.values()) {
                VmPayload vm = new VmPayload();
                vm.id            = node.nodeId;
                vm.mips          = node.totalCpuCores * 1000.0;
                vm.ramMb         = node.totalRamMb * (1 - node.currentRamUtil);
                vm.storageMb     = node.totalStorageMb;
                vm.bandwidthMbps = node.totalBwMbps;
                vm.provider      = node.provider;
                vm.zone          = node.zone;
                req.vms.add(vm);
            }
        }
        return req;
    }

    private double computeJFI(List<ClusterState.NodeMetrics> nodes) {
        if (nodes.isEmpty()) return 1.0;
        double sumX = 0, sumX2 = 0;
        for (var n : nodes) { sumX += n.taskCount; sumX2 += n.taskCount * n.taskCount; }
        return sumX2 == 0 ? 1.0 : (sumX * sumX) / (nodes.size() * sumX2);
    }
}
