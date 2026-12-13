package com.samoga.parser;

/**
 * Storage and bandwidth demands for trace tasks, which the Alibaba 2018
 * batch_task table does not record.
 *
 * <h2>Models</h2>
 * <ul>
 *   <li>{@code proxy} (earlier experiments): storage = 500 MB + 0.5 x RAM,
 *       bandwidth = 10 Mbps + 100 x cores. Fully determined by RAM and CPU.</li>
 *   <li>{@code lognormal} (default): independent of RAM and CPU and of each
 *       other. Storage ~ LogNormal(median 2,048 MB, sigma 1.0), truncated to
 *       [100 MB, 102,400 MB]. Bandwidth ~ LogNormal(median 100 Mbps, sigma 1.0),
 *       truncated to [1 Mbps, 1,000 Mbps]. Values outside the range are clamped.</li>
 * </ul>
 *
 * <p>These distributions are modelling assumptions, not trace measurements.
 * Each task's values depend only on its trace row number and the resource
 * seed, so a task keeps the same storage and bandwidth whichever sample it
 * appears in, and the GA seed has no effect on the workload.
 */
public final class ResourceDemandModel {

    public static final double STORAGE_MEDIAN_MB = 2_048.0;
    public static final double STORAGE_SIGMA = 1.0;
    public static final double STORAGE_MIN_MB = 100.0;
    public static final double STORAGE_MAX_MB = 102_400.0;

    public static final double BW_MEDIAN_MBPS = 100.0;
    public static final double BW_SIGMA = 1.0;
    public static final double BW_MIN_MBPS = 1.0;
    public static final double BW_MAX_MBPS = 1_000.0;

    private static final long STORAGE_SALT = 0x5354_4F52_4147_45L; // "STORAGE"
    private static final long BW_SALT      = 0x0042_414E_4457_4944L; // "BANDWID"

    private ResourceDemandModel() { }

    public static double storageMb(long sourceRow, long resourceSeed) {
        return lognormal(sourceRow, resourceSeed, STORAGE_SALT,
                STORAGE_MEDIAN_MB, STORAGE_SIGMA, STORAGE_MIN_MB, STORAGE_MAX_MB);
    }

    public static double bandwidthMbps(long sourceRow, long resourceSeed) {
        return lognormal(sourceRow, resourceSeed, BW_SALT,
                BW_MEDIAN_MBPS, BW_SIGMA, BW_MIN_MBPS, BW_MAX_MBPS);
    }

    public static String describe(long resourceSeed) {
        return String.format(java.util.Locale.ROOT,
                "storage ~ LogNormal(median %.0f MB, sigma %.1f) clamped to [%.0f, %.0f] MB; "
                        + "bandwidth ~ LogNormal(median %.0f Mbps, sigma %.1f) clamped to [%.0f, %.0f] Mbps; "
                        + "resource seed %d",
                STORAGE_MEDIAN_MB, STORAGE_SIGMA, STORAGE_MIN_MB, STORAGE_MAX_MB,
                BW_MEDIAN_MBPS, BW_SIGMA, BW_MIN_MBPS, BW_MAX_MBPS, resourceSeed);
    }

    private static double lognormal(long row, long seed, long salt,
                                    double median, double sigma, double min, double max) {
        long h1 = mix64(row * 0x9E3779B97F4A7C15L ^ seed ^ salt);
        long h2 = mix64(h1 ^ 0xD1B54A32D192ED03L);
        // Two uniforms in (0, 1] and [0, 1), Box-Muller standard normal.
        double u1 = ((h1 >>> 11) + 1.0) / 9007199254740992.0;
        double u2 = (h2 >>> 11) / 9007199254740992.0;
        double z = Math.sqrt(-2.0 * Math.log(u1)) * Math.cos(2.0 * Math.PI * u2);
        double value = median * Math.exp(sigma * z);
        return Math.max(min, Math.min(max, value));
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
        z = (z ^ (z >>> 27)) * 0x94d049bb133111ebL;
        return z ^ (z >>> 31);
    }
}
