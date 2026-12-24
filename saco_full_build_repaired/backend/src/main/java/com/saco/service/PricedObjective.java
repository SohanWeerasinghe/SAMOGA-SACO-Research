package com.saco.service;

import com.saco.model.ComparisonModels.CostModel;
import com.saco.model.Models.OptimizeRequest;
import com.samoga.encoder.DecimalEncoder;
import com.samoga.engine.MultiResourceObjective;

/**
 * The SAMOGA evaluator with cost as an extra goal:
 *
 *   fitness = (1 - weight) * SAMOGA fitness + weight * cost / lowest possible cost
 *
 * A VM is paid for the time it is busy. The lowest possible cost puts every
 * task on the VM that runs it for the least money, so the cost part is at
 * least 1, like the makespan part. Without prices this is the plain evaluator.
 */
final class PricedObjective extends MultiResourceObjective {

    private final double weight;
    private final double[][] dollars;   // [task][vm], null without prices
    private double cheapest;

    private PricedObjective(int tasks, int vms, OptimizeRequest w, boolean[][] eligible, CostModel cost) {
        super(tasks, vms);
        weight = cost == null ? 0 : cost.weight;
        dollars = cost == null ? null : new double[tasks][vms];
        if (cost == null) return;
        for (int t = 0; t < tasks; t++) {
            double lowest = Double.MAX_VALUE;
            for (int v = 0; v < vms; v++) {
                double seconds = SamogaOrchestrationService.lengthOf(w.tasks.get(t))
                        / SamogaOrchestrationService.mipsOf(w.vms.get(v));
                dollars[t][v] = seconds / 3600 * cost.pricesPerHour[v];
                if (eligible == null || eligible[t][v]) lowest = Math.min(lowest, dollars[t][v]);
            }
            cheapest += lowest;
        }
    }

    static PricedObjective of(OptimizeRequest w, boolean[][] eligible, CostModel cost) {
        return (PricedObjective) SamogaOrchestrationService.buildObjective(w,
                (tasks, vms) -> new PricedObjective(tasks, vms, w, eligible, cost));
    }

    static void validate(CostModel cost, int vms) {
        if (cost == null) return;
        if (!(cost.weight >= 0 && cost.weight <= 1))
            throw new IllegalArgumentException("The cost weight must be between 0 and 1");
        if (cost.pricesPerHour == null || cost.pricesPerHour.length != vms)
            throw new IllegalArgumentException("Every VM needs a price per hour");
        for (double price : cost.pricesPerHour)
            if (!Double.isFinite(price) || price <= 0)
                throw new IllegalArgumentException("Every price per hour must be more than 0");
    }

    @Override public double evaluate(DecimalEncoder schedule) {
        double fitness = super.evaluate(schedule);
        return weight == 0 ? fitness : (1 - weight) * fitness + weight * cost(schedule) / cheapest;
    }

    /** What the schedule costs in dollars, or null without prices. */
    Double cost(DecimalEncoder schedule) {
        if (dollars == null) return null;
        double sum = 0;
        for (int t = 0; t < dollars.length; t++) sum += dollars[t][schedule.getVmForTask(t)];
        return sum;
    }

    /** The parts of the fitness before weighting, or null without prices. */
    double[] parts(ObjectiveBreakdown measured, DecimalEncoder schedule) {
        return dollars == null ? null : new double[] {measured.makespan, measured.ramImbalance,
                measured.storageImbalance, measured.bwImbalance, measured.fairnessPenalty,
                cost(schedule) / cheapest,
                Double.isNaN(measured.cpuImbalance) ? 0 : measured.cpuImbalance};
    }
}
