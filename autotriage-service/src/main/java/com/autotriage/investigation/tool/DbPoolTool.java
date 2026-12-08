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
 * Deterministic database connection pool tool.
 * <p>
 * Queries Prometheus for HikariCP metrics:
 * 1. hikaricp_connections_active
 * 2. hikaricp_connections_pending
 * 3. hikaricp_connections_max
 * 4. hikaricp_connections_idle
 * <p>
 * Gracefully falls back to scenario telemetry simulation if Prometheus is unreachable.
 */
@Component
public class DbPoolTool {

    private static final Logger log = LoggerFactory.getLogger(DbPoolTool.class);

    private final RestClient restClient;
    private final TelemetrySimulationService simulationService;

    public DbPoolTool(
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

    @Tool(description = "Query database connection pool metrics (active, pending, max, idle connections) for PostgreSQL-backed services")
    public String getDatabaseMetrics(String serviceName) {
        log.info("Executing DbPoolTool getDatabaseMetrics for service={}", serviceName);

        try {
            Map<String, String> queries = new LinkedHashMap<>();
            queries.put("connections_active", String.format("hikaricp_connections_active{job=\"%s\"}", serviceName));
            queries.put("connections_pending", String.format("hikaricp_connections_pending{job=\"%s\"}", serviceName));
            queries.put("connections_max", String.format("hikaricp_connections_max{job=\"%s\"}", serviceName));
            queries.put("connections_idle", String.format("hikaricp_connections_idle{job=\"%s\"}", serviceName));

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
            log.debug("Live Prometheus DB metrics query failed ({}). Serving simulated metrics for service={}", e.getMessage(), serviceName);
        }

        return simulationService.getDatabaseMetricsForService(serviceName);
    }
}
