package com.autotriage.investigation.tool;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Deterministic SRE metrics tool.
 * <p>
 * Evaluates core telemetry signals via Prometheus:
 * 1. HTTP 5xx error rate
 * 2. HTTP p95 latency curve
 * 3. Process CPU utilization
 * 4. JVM heap memory footprint
 * <p>
 * Gracefully falls back to scenario telemetry simulation if Prometheus is unreachable.
 */
@Component
public class MetricsTool {

    private static final Logger log = LoggerFactory.getLogger(MetricsTool.class);

    private final RestClient restClient;
    private final TelemetrySimulationService simulationService;

    public MetricsTool(
            @Value("${autotriage.telemetry.prometheus-url:http://localhost:9090}") String prometheusUrl,
            TelemetrySimulationService simulationService) {
        this.simulationService = simulationService;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(500));
        requestFactory.setReadTimeout(Duration.ofMillis(800));

        this.restClient = RestClient.builder()
                .baseUrl(prometheusUrl)
                .requestFactory(requestFactory)
                .build();
    }

    @Tool(description = "Query Prometheus metrics (HTTP 5xx error rate, p95 latency, CPU utilization, and JVM heap memory) for a specific service (e.g. payment-service, order-service)")
    public String getServiceMetrics(String serviceName) {
        log.info("Executing MetricsTool getServiceMetrics for service={}", serviceName);

        try {
            Map<String, String> queries = new LinkedHashMap<>();
            queries.put("error_rate_5xx", String.format("sum(rate(http_server_requests_seconds_count{status=~\"5..\",job=\"%s\"}[1m]))", serviceName));
            queries.put("p95_latency_seconds", String.format("histogram_quantile(0.95, sum(rate(http_server_requests_seconds_bucket{job=\"%s\"}[1m])) by (le))", serviceName));
            queries.put("process_cpu_usage", String.format("process_cpu_usage{job=\"%s\"}", serviceName));
            queries.put("jvm_memory_used_bytes", String.format("jvm_memory_used_bytes{area=\"heap\",job=\"%s\"}", serviceName));

            StringBuilder sb = new StringBuilder();
            boolean hadLiveResult = false;

            for (Map.Entry<String, String> entry : queries.entrySet()) {
                String metricName = entry.getKey();
                String promQl = entry.getValue();

                String res = restClient.get()
                        .uri(uriBuilder -> uriBuilder
                                .path("/api/v1/query")
                                .queryParam("query", promQl)
                                .build())
                        .retrieve()
                        .body(String.class);

                if (res != null && res.contains("\"result\":[") && !res.contains("\"result\":[]")) {
                    hadLiveResult = true;
                    sb.append(metricName).append(": ").append(res).append("\n");
                }
            }

            if (hadLiveResult) {
                return sb.toString();
            }
        } catch (Exception e) {
            log.debug("Live Prometheus query failed ({}). Serving simulated metrics for service={}", e.getMessage(), serviceName);
        }

        return simulationService.getMetricsForService(serviceName);
    }
}
