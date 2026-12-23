package com.saco.service;

import com.saco.model.Models.OptimizeRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Keeps experiments small when SACO runs on a public server (saco.online=true),
 * so that one visitor cannot keep it busy for hours. Without it there are no limits.
 */
@Component
public class OnlineLimits {

    static final int MAX_TASKS = 1000, MAX_VMS = 200, MAX_POPULATION = 1000, MAX_RUNNING = 3;

    private final boolean online;
    private final long maxWork;

    public OnlineLimits(@Value("${saco.online:false}") boolean online,
                        @Value("${saco.online.max-work:200000000}") long maxWork) {
        this.online = online;
        this.maxWork = maxWork;
    }

    public boolean online() { return online; }

    /**
     * Refuses an experiment that is too big for the server.
     *
     * @param runs    how often the workload is scheduled
     * @param running experiments of this kind that have not finished yet
     */
    void check(OptimizeRequest w, long runs, long running) {
        if (!online) return;
        if (w.tasks.size() > MAX_TASKS || w.vms.size() > MAX_VMS || w.populationSize > MAX_POPULATION)
            throw refused("The online version takes up to " + MAX_TASKS + " tasks, " + MAX_VMS
                    + " VMs and a population of " + MAX_POPULATION + ".");
        double evaluations = w.maxEvaluations > 0
                ? w.maxEvaluations : (double) w.maxGenerations * w.populationSize;
        double work = w.tasks.size() * evaluations * runs;
        if (work > maxWork)
            throw refused(String.format(java.util.Locale.ROOT,
                    "This experiment is %.1f times too big for the online version. "
                    + "Use fewer tasks, seeds or evaluations.", Math.ceil(10 * work / maxWork) / 10));
        if (running >= MAX_RUNNING)
            throw new IllegalArgumentException(
                    "The online version is busy with other experiments. Try again in a few minutes.");
    }

    private static IllegalArgumentException refused(String reason) {
        return new IllegalArgumentException(reason + " SACO on your own computer has no such limit.");
    }
}
