package com.samoga.parser;

import com.opencsv.CSVReader;
import com.opencsv.exceptions.CsvException;

import java.io.*;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.GZIPInputStream;

/**
 * Legacy Google task_events CSV workload preprocessor.
 *
 * <p>Supports plain/gzipped legacy task_events CSV, not Google 2019 v3 records
 * or task_usage samples. Each SUBMIT row becomes a task; repeated IDs are not
 * deduplicated. Length and bandwidth are derived proxies, not measured values.
 * <p>Column mappings for the supported task_events CSV schema:
 * <pre>
 *   0  timestamp
 *   1  missing info
 *   2  job_id
 *   3  task_index
 *   4  machine_id
 *   5  event_type   (0=SUBMIT, 1=SCHEDULE, 2=EVICT, 4=FINISH, ...)
 *   6  user
 *   7  scheduling_class
 *   8  priority
 *   9  cpu_request
 *   10 ram_request
 *   11 disk_space_request
 *   12 different_machines_restriction
 * </pre>
 *
 * <p>Resource units in the trace are normalized (fraction of max machine capacity).
 * We scale them to absolute values using configurable machine capacity parameters.
 */
public class GoogleTraceParser {

    // -------------------------------------------------------------------------
    // Output record
    // -------------------------------------------------------------------------

    public static class TaskSpec {
        public long   jobId;
        public int    taskIndex;
        public double cpuRequest;    // normalized [0,1]
        public double ramRequest;    // normalized [0,1]
        public double diskRequest;   // normalized [0,1]
        public double bwRequest;     // estimated from scheduling class
        public long   submitTime;    // microseconds
        public int    priority;
        public int    schedulingClass;

        // Scaled to absolute units (set by scaleToAbsolute())
        public double mips;          // MIPS
        public double ramMb;
        public double storageMb;
        public double bwMbps;
        public long   lengthMI;      // cloudlet length in Million Instructions

        @Override public String toString() {
            return String.format("Task[job=%d task=%d MIPS=%.1f RAM=%.0fMB BW=%.1fMbps]",
                    jobId, taskIndex, mips, ramMb, bwMbps);
        }
    }

    // -------------------------------------------------------------------------
    // Machine capacity constants (configurable)
    // -------------------------------------------------------------------------

    private double maxMachineMips    = 3000.0;   // MIPS per full machine
    private double maxMachineRamMb   = 128_000;  // 128 GB
    private double maxMachineDiskMb  = 2_000_000; // 2 TB
    private double maxMachineBwMbps  = 10_000;   // 10 Gbps
    private long   baseLengthMI      = 1_000;    // MI per normalized CPU unit

    // Bandwidth estimation per scheduling class (0–3)
    private static final double[] BW_BY_CLASS = { 0.01, 0.05, 0.15, 0.30 };

    // -------------------------------------------------------------------------
    // Parsing
    // -------------------------------------------------------------------------

    /**
     * Parse a task_events file (gzip or plain CSV) and return all SUBMIT events.
     *
     * @param filePath path to the CSV or CSV.gz file
     * @param maxTasks maximum number of tasks to return (0 = unlimited)
     * @return list of parsed {@link TaskSpec} objects
     */
    public List<TaskSpec> parseTaskEvents(String filePath, int maxTasks) throws IOException {
        List<TaskSpec> tasks = new ArrayList<>();
        Reader reader = openReader(filePath);

        try (CSVReader csv = new CSVReader(reader)) {
            try {
                while (maxTasks <= 0 || tasks.size() < maxTasks) {
                    String[] row = csv.readNext();
                    if (row == null) break;
                    if (row.length < 11) continue;
    
                    // Only process SUBMIT events (event_type = 0)
                    int eventType = parseIntSafe(row, 5, -1);
                    if (eventType != 0) continue;
    
                    TaskSpec spec = new TaskSpec();
                    spec.submitTime      = parseLongSafe(row, 0, 0L);
                    spec.jobId           = parseLongSafe(row, 2, 0L);
                    spec.taskIndex       = parseIntSafe(row, 3, 0);
                    spec.schedulingClass = parseIntSafe(row, 7, 0);
                    spec.priority        = parseIntSafe(row, 8, 0);
                    spec.cpuRequest      = parseDoubleSafe(row, 9,  0.01);
                    spec.ramRequest      = parseDoubleSafe(row, 10, 0.01);
                    spec.diskRequest     = parseDoubleSafe(row, 11, 0.01);
    
                    // Bandwidth estimated from scheduling class
                    int sc = Math.max(0, Math.min(spec.schedulingClass, BW_BY_CLASS.length - 1));
                    spec.bwRequest = BW_BY_CLASS[sc];
    
                    scaleToAbsolute(spec);
                    tasks.add(spec);
                }
            } catch (CsvException e) {
                throw new IOException("CSV parse error in " + filePath, e);
            }
        }

        System.out.printf("[Parser] Loaded %d tasks from %s%n", tasks.size(), filePath);
        return tasks;
    }

    /**
     * Parse multiple task_events files and aggregate.
     *
     * @param filePattern glob-style pattern not yet supported; pass a list
     * @param files       list of file paths
     * @param maxTasks    cap across all files
     */
    public List<TaskSpec> parseMultipleFiles(List<String> files, int maxTasks) throws IOException {
        List<TaskSpec> all = new ArrayList<>();
        for (String f : files) {
            int remaining = (maxTasks > 0) ? (maxTasks - all.size()) : 0;
            all.addAll(parseTaskEvents(f, remaining));
            if (maxTasks > 0 && all.size() >= maxTasks) break;
        }
        return all;
    }

    // -------------------------------------------------------------------------
    // Resource array extraction (for SAMOGA engine)
    // -------------------------------------------------------------------------

    /** @return double[] of MIPS values, one per task */
    public static double[] extractMips(List<TaskSpec> tasks) {
        return tasks.stream().mapToDouble(t -> t.mips).toArray();
    }

    /** @return double[] of RAM values in MB, one per task */
    public static double[] extractRamMb(List<TaskSpec> tasks) {
        return tasks.stream().mapToDouble(t -> t.ramMb).toArray();
    }

    /** @return double[] of storage values in MB, one per task */
    public static double[] extractStorageMb(List<TaskSpec> tasks) {
        return tasks.stream().mapToDouble(t -> t.storageMb).toArray();
    }

    /** @return double[] of bandwidth values in Mbps, one per task */
    public static double[] extractBwMbps(List<TaskSpec> tasks) {
        return tasks.stream().mapToDouble(t -> t.bwMbps).toArray();
    }

    /** @return long[] of cloudlet lengths in MI, one per task */
    public static long[] extractLengthsMI(List<TaskSpec> tasks) {
        return tasks.stream().mapToLong(t -> t.lengthMI).toArray();
    }

    // -------------------------------------------------------------------------
    // Scaling
    // -------------------------------------------------------------------------

    private void scaleToAbsolute(TaskSpec spec) {
        // Clamp normalized values to [0.001, 1.0] to avoid zero-length tasks
        double cpu  = Math.max(0.001, Math.min(1.0, spec.cpuRequest));
        double ram  = Math.max(0.001, Math.min(1.0, spec.ramRequest));
        double disk = Math.max(0.001, Math.min(1.0, spec.diskRequest));
        double bw   = Math.max(0.001, Math.min(1.0, spec.bwRequest));

        spec.mips      = cpu  * maxMachineMips;
        spec.ramMb     = ram  * maxMachineRamMb;
        spec.storageMb = disk * maxMachineDiskMb;
        spec.bwMbps    = bw   * maxMachineBwMbps;
        spec.lengthMI  = Math.max(100L, (long)(cpu * baseLengthMI * 100));
    }

    // -------------------------------------------------------------------------
    // I/O helpers
    // -------------------------------------------------------------------------

    private Reader openReader(String filePath) throws IOException {
        InputStream raw = new FileInputStream(filePath);
        if (filePath.endsWith(".gz")) {
            raw = new GZIPInputStream(raw);
        }
        return new InputStreamReader(raw);
    }

    private int parseIntSafe(String[] row, int col, int defaultVal) {
        try { return Integer.parseInt(row[col].trim()); }
        catch (NumberFormatException | ArrayIndexOutOfBoundsException e) { return defaultVal; }
    }

    private long parseLongSafe(String[] row, int col, long defaultVal) {
        try { return Long.parseLong(row[col].trim()); }
        catch (NumberFormatException | ArrayIndexOutOfBoundsException e) { return defaultVal; }
    }

    private double parseDoubleSafe(String[] row, int col, double defaultVal) {
        try {
            String s = row[col].trim();
            double value = s.isEmpty() ? defaultVal : Double.parseDouble(s);
            return Double.isFinite(value) ? value : defaultVal;
        }
        catch (NumberFormatException | ArrayIndexOutOfBoundsException e) { return defaultVal; }
    }

    // -------------------------------------------------------------------------
    // Configuration setters
    // -------------------------------------------------------------------------

    public GoogleTraceParser setMaxMachineMips(double v)   { maxMachineMips = v;   return this; }
    public GoogleTraceParser setMaxMachineRamMb(double v)  { maxMachineRamMb = v;  return this; }
    public GoogleTraceParser setMaxMachineDiskMb(double v) { maxMachineDiskMb = v; return this; }
    public GoogleTraceParser setMaxMachineBwMbps(double v) { maxMachineBwMbps = v; return this; }
    public GoogleTraceParser setBaseLengthMI(long v)       { baseLengthMI = v;     return this; }
}
