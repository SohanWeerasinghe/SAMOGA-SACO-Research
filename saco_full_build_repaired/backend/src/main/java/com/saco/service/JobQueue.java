package com.saco.service;

import com.saco.model.ComparisonModels.JobStatus;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Long experiments made of many runs, started here and polled by id. */
@Component
public class JobQueue {

    private static final int KEPT_JOBS = 20;

    interface Work<T> { T run(Job<T> job) throws Exception; }

    static class Job<T> {
        final String id = "job-" + UUID.randomUUID().toString().substring(0, 8);
        final Class<T> type;
        final int total;
        final AtomicInteger completed = new AtomicInteger();
        volatile String status = "RUNNING";
        volatile String phase = "Waiting";
        volatile String error;
        volatile boolean stop;
        volatile T result;

        Job(Class<T> type, int total) {
            this.type = type;
            this.total = total;
        }

        /** Fills in the status and returns the result, or null when there is none yet. */
        T report(JobStatus out) {
            out.id = id;
            out.status = status;
            out.phase = phase;
            out.completedRuns = completed.get();
            out.totalRuns = total;
            out.error = error;
            return "COMPLETE".equals(out.status) ? result : null;
        }
    }

    private final Map<String, Job<?>> jobs = Collections.synchronizedMap(new LinkedHashMap<>());

    // Jobs run one after another; the runs inside one share the workers.
    private final ExecutorService queue = Executors.newSingleThreadExecutor();
    private final ExecutorService workers = Executors.newFixedThreadPool(
            Math.max(1, Runtime.getRuntime().availableProcessors() - 1));

    @PreDestroy
    void shutdown() {
        queue.shutdownNow();
        workers.shutdownNow();
    }

    <T> String submit(Class<T> type, int totalRuns, Work<T> work) {
        Job<T> job = new Job<>(type, totalRuns);
        synchronized (jobs) {
            jobs.put(job.id, job);
            Iterator<Job<?>> oldest = jobs.values().iterator();
            while (jobs.size() > KEPT_JOBS && oldest.hasNext())
                if (!"RUNNING".equals(oldest.next().status)) oldest.remove();
        }
        queue.submit(() -> {
            try {
                job.result = work.run(job);
                job.phase = "Finished";
                job.status = "COMPLETE";
            } catch (CancellationException e) {
                job.status = "STOPPED";
            } catch (Exception e) {
                job.stop = true;   // skip the runs still waiting
                job.error = e.getMessage() == null ? e.toString() : e.getMessage();
                job.status = "FAILED";
            }
        });
        return job.id;
    }

    <R> Future<R> startRun(Job<?> job, Callable<R> run) {
        return workers.submit(() -> {
            if (job.stop) throw new CancellationException();
            R result = run.call();
            job.completed.incrementAndGet();
            return result;
        });
    }

    /** Jobs that are waiting or running. */
    long running() {
        synchronized (jobs) {
            return jobs.values().stream().filter(job -> "RUNNING".equals(job.status)).count();
        }
    }

    /** Null when there is no job of this type with this id. */
    @SuppressWarnings("unchecked")
    <T> Job<T> find(String id, Class<T> type) {
        Job<?> job = jobs.get(id);
        return job != null && job.type == type ? (Job<T>) job : null;
    }

    boolean stop(String id, Class<?> type) {
        Job<?> job = find(id, type);
        if (job == null) return false;
        job.stop = true;
        return true;
    }
}
