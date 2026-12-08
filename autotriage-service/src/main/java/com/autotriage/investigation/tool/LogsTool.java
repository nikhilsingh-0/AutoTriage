package com.autotriage.investigation.tool;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

/**
 * Deterministic SRE log investigation tool with mandatory Java-level token protection.
 * <p>
 * Per Section 8:
 * - Queries Loki structured logs or correlated distributed traces
 * - Extracts top 10 unique error lines
 * - Collapses duplicate stack frames
 * - Strictly caps output payload at 1,200 characters to prevent LLM context bloat
 */
@Component
public class LogsTool {

    private static final Logger log = LoggerFactory.getLogger(LogsTool.class);
    public static final int MAX_LOG_PAYLOAD_CHARS = 1200;
    private static final int MAX_UNIQUE_ERROR_LINES = 10;

    private final RestClient restClient;
    private final TelemetrySimulationService simulationService;

    public LogsTool(
            @Value("${autotriage.telemetry.loki-url:http://localhost:3100}") String lokiUrl,
            TelemetrySimulationService simulationService) {
        this.simulationService = simulationService;

        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(500));
        requestFactory.setReadTimeout(Duration.ofMillis(800));

        this.restClient = RestClient.builder()
                .baseUrl(lokiUrl)
                .requestFactory(requestFactory)
                .build();
    }

    @Tool(description = "Search structured error logs in Loki for a service (e.g. payment-service) or traceId filter (e.g. {traceId=\"...\"}). Returns capped, deduplicated error lines.")
    public String searchLogs(String queryOrService) {
        log.info("Executing LogsTool searchLogs with queryOrService='{}'", queryOrService);

        String rawLogs = fetchRawLogs(queryOrService);
        if (rawLogs == null || rawLogs.isBlank()) {
            rawLogs = simulationService.getLogsForService(queryOrService);
        }

        return sanitizeAndCapLogPayload(rawLogs);
    }

    @Tool(description = "Correlate cross-service distributed trace hops by searching logs for a specific W3C traceId across all microservices")
    public String searchLogsByTraceId(String traceId) {
        log.info("Executing LogsTool searchLogsByTraceId with traceId='{}'", traceId);

        String query = String.format("{traceId=\"%s\"}", traceId.trim());
        String rawLogs = fetchRawLogs(query);
        if (rawLogs == null || rawLogs.isBlank()) {
            rawLogs = simulationService.getLogsForService("order-service");
        }

        return sanitizeAndCapLogPayload(rawLogs);
    }

    private String fetchRawLogs(String queryOrService) {
        try {
            String logQl;
            if (queryOrService.startsWith("{")) {
                logQl = queryOrService;
            } else {
                logQl = String.format("{service=\"%s\"} |= \"ERROR\"", queryOrService);
            }

            String response = restClient.get()
                    .uri(uriBuilder -> uriBuilder
                            .path("/loki/api/v1/query_range")
                            .queryParam("query", logQl)
                            .queryParam("limit", "20")
                            .build())
                    .retrieve()
                    .body(String.class);

            if (response != null && !response.isBlank() && response.contains("result") && !response.contains("\"result\":[]")) {
                return response;
            }
        } catch (Exception e) {
            log.debug("Live Loki query failed ({}). Falling back to simulated logs.", e.getMessage());
        }
        return null;
    }

    /**
     * Mandatory token protection:
     * 1. Extracts distinct non-redundant error lines
     * 2. Collapses repetitive stack frames
     * 3. Limits to top 10 unique lines
     * 4. Caps overall string at 1,200 characters
     */
    public String sanitizeAndCapLogPayload(String rawLogs) {
        if (rawLogs == null || rawLogs.isBlank()) {
            return "No matching log entries found.";
        }

        String[] lines = rawLogs.split("\\r?\\n");
        Set<String> uniqueErrorLines = new LinkedHashSet<>();
        boolean insideStack = false;

        for (String line : lines) {
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                continue;
            }

            // Collapse deep internal repetitive stack frames
            if (trimmed.startsWith("at org.springframework.") || trimmed.startsWith("at java.base/")
                    || trimmed.startsWith("at org.apache.tomcat.") || trimmed.startsWith("at org.apache.catalina.")
                    || trimmed.startsWith("at io.micrometer.") || trimmed.startsWith("... ") && trimmed.endsWith(" more")) {
                if (!insideStack) {
                    uniqueErrorLines.add("    [... internal runtime stack frames collapsed ...]");
                    insideStack = true;
                }
                continue;
            } else {
                insideStack = false;
            }

            uniqueErrorLines.add(trimmed);
            if (uniqueErrorLines.size() >= MAX_UNIQUE_ERROR_LINES) {
                break;
            }
        }

        StringBuilder sb = new StringBuilder();
        for (String errLine : uniqueErrorLines) {
            if (sb.length() + errLine.length() + 1 > MAX_LOG_PAYLOAD_CHARS - 60) {
                sb.append("\n... [truncated to 1,200 chars for token protection]");
                break;
            }
            if (sb.length() > 0) {
                sb.append("\n");
            }
            sb.append(errLine);
        }

        if (sb.length() > MAX_LOG_PAYLOAD_CHARS) {
            return sb.substring(0, MAX_LOG_PAYLOAD_CHARS - 50) + "\n... [truncated to 1,200 chars]";
        }

        return sb.toString();
    }
}
