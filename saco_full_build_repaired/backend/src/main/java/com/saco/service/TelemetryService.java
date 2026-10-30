package com.saco.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * TelemetryService — scrapes live metrics from Prometheus or Kubernetes Metrics API.
 *
 * In production, configure prometheus.url in application.properties.
 * Falls back to synthetic metrics when Prometheus is unavailable (dev mode).
 */
@Service
public class TelemetryService {

    @Value("${saco.prometheus.url:}")
    private String prometheusUrl;

    @Value("${saco.telemetry.interval-ms:15000}")
    private long intervalMs;

    private final Map<String, Object> latestMetrics = new ConcurrentHashMap<>();
    private final WebClient           webClient     = WebClient.create();
    private final Random              rng           = new Random();

    // ─── Scheduled scrape ────────────────────────────────────────────────────

    @Scheduled(fixedDelayString = "${saco.telemetry.interval-ms:15000}")
    public void scrapeMetrics() {
        if (prometheusUrl != null && !prometheusUrl.isBlank()) {
            scrapePrometheus();
        } else {
            generateSyntheticMetrics();  // dev mode
        }
    }

    // ─── Prometheus scrape ────────────────────────────────────────────────────

    private void scrapePrometheus() {
        // Query Prometheus HTTP API for key metrics
        String[] queries = {
            "node_cpu_seconds_total",
            "node_memory_MemAvailable_bytes",
            "node_network_transmit_bytes_total",
            "container_cpu_usage_seconds_total"
        };

        for (String query : queries) {
            try {
                String url = prometheusUrl + "/api/v1/query?query=" + query;
                String body = webClient.get().uri(url)
                    .retrieve().bodyToMono(String.class)
                    .block();
                latestMetrics.put(query, body);
            } catch (Exception e) {
                // Prometheus unreachable — use synthetic
                generateSyntheticMetrics();
                return;
            }
        }
        latestMetrics.put("source", "prometheus");
        latestMetrics.put("scrapeTime", System.currentTimeMillis());
    }

    // ─── Synthetic metrics (dev mode) ────────────────────────────────────────

    private void generateSyntheticMetrics() {
        latestMetrics.put("source",       "synthetic");
        latestMetrics.put("scrapeTime",   System.currentTimeMillis());
        latestMetrics.put("avgCpuUtil",   0.35 + rng.nextGaussian() * 0.05);
        latestMetrics.put("avgRamUtil",   0.55 + rng.nextGaussian() * 0.05);
        latestMetrics.put("avgStorageUtil",0.30 + rng.nextGaussian() * 0.03);
        latestMetrics.put("avgBwUtil",    0.20 + rng.nextGaussian() * 0.04);
        latestMetrics.put("taskQueueLen", (int)(rng.nextDouble() * 500));
        latestMetrics.put("jfi",          0.95 + rng.nextDouble() * 0.04);
        latestMetrics.put("rsi",          0.92 + rng.nextDouble() * 0.07);

        // Simulated per-node breakdown (10 nodes)
        List<Map<String, Object>> nodes = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            nodes.add(Map.of(
                "nodeId",   "node-" + i,
                "cpuUtil",   Math.max(0, 0.3 + rng.nextGaussian() * 0.15),
                "ramUtil",   Math.max(0, 0.5 + rng.nextGaussian() * 0.10),
                "taskCount", (int)(rng.nextDouble() * 80)
            ));
        }
        latestMetrics.put("nodes", nodes);
    }

    public Map<String, Object> getLatestMetrics() {
        if (latestMetrics.isEmpty()) scrapeMetrics();
        return new HashMap<>(latestMetrics);
    }
}
