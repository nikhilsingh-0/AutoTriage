package com.autotriage.investigation.tool;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PostConstruct;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.ResourceLoader;
import org.springframework.stereotype.Service;

@Service
public class TelemetrySimulationService {

    private static final Logger log = LoggerFactory.getLogger(TelemetrySimulationService.class);
    private static final ObjectMapper OBJECT_MAPPER = new ObjectMapper()
            .configure(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES, false);

    private final ResourceLoader resourceLoader;
    private final List<SimulationScenario> scenarios = new ArrayList<>();

    public TelemetrySimulationService(ResourceLoader resourceLoader) {
        this.resourceLoader = resourceLoader;
    }

    @PostConstruct
    public void loadScenarios() {
        try {
            Resource resource = resourceLoader.getResource("classpath:telemetry/scenarios.json");
            if (resource.exists()) {
                try (InputStream is = resource.getInputStream()) {
                    List<SimulationScenario> loaded = OBJECT_MAPPER.readValue(is,
                            new TypeReference<List<SimulationScenario>>() {
                            });
                    scenarios.clear();
                    scenarios.addAll(loaded);
                    log.info("Loaded {} telemetry simulation scenarios from scenarios.json", scenarios.size());
                }
            } else {
                log.warn("telemetry/scenarios.json not found on classpath");
            }
        } catch (Exception e) {
            log.error("Failed to load telemetry simulation scenarios", e);
        }
    }

    public Optional<SimulationScenario> findById(String id) {
        if (id == null) return Optional.empty();
        return scenarios.stream()
                .filter(s -> id.equalsIgnoreCase(s.id()))
                .findFirst();
    }

    public void addScenario(SimulationScenario scenario) {
        if (scenario == null) return;
        scenarios.removeIf(s -> s.id().equalsIgnoreCase(scenario.id()));
        scenarios.add(0, scenario);
    }

    public void loadScenarioFromFile(File file) {
        if (file == null || !file.exists()) return;
        try {
            SimulationScenario scenario = OBJECT_MAPPER.readValue(file, SimulationScenario.class);
            addScenario(scenario);
            log.info("Successfully loaded scenario '{}' from {}", scenario.id(), file.getName());
        } catch (Exception e) {
            log.error("Failed to load simulation scenario from file: {}", file.getAbsolutePath(), e);
        }
    }

    public Optional<SimulationScenario> findBestMatch(String serviceName) {
        return findBestMatch(serviceName, null);
    }

    public Optional<SimulationScenario> findBestMatch(String serviceName, String title) {
        ScenarioContextHolder.ScenarioContext context = ScenarioContextHolder.getContext();
        String activeTitle = (title != null && !title.isBlank()) ? title : (context != null ? context.incidentTitle() : null);
        String activeService = (serviceName != null && !serviceName.isBlank()) ? serviceName : (context != null ? context.serviceName() : null);

        // 1. Match against title / keywords if available (HIGHEST PRIORITY)
        if (activeTitle != null && !activeTitle.isBlank()) {
            String lowerTitle = activeTitle.toLowerCase().trim();

            // Check keywords first
            for (SimulationScenario s : scenarios) {
                if (s.triggerKeywords() != null) {
                    for (String kw : s.triggerKeywords()) {
                        if (lowerTitle.contains(kw.toLowerCase())) {
                            log.debug("Matched scenario '{}' by keyword '{}' in title '{}'", s.id(), kw, activeTitle);
                            return Optional.of(s);
                        }
                    }
                }
            }

            // Direct title equality or containment
            for (SimulationScenario s : scenarios) {
                if (s.incidentTitle() != null) {
                    String scenarioTitle = s.incidentTitle().toLowerCase();
                    if (scenarioTitle.equals(lowerTitle) || lowerTitle.contains(scenarioTitle) || scenarioTitle.contains(lowerTitle)) {
                        log.debug("Matched scenario by title: {}", s.id());
                        return Optional.of(s);
                    }
                }
            }
        }

        // 2. Match on service name
        if (activeService != null && !activeService.isBlank()) {
            String search = activeService.toLowerCase().trim();
            for (SimulationScenario s : scenarios) {
                if (s.serviceName() != null && s.serviceName().equalsIgnoreCase(search)) {
                    log.debug("Matched scenario by serviceName: {}", s.id());
                    return Optional.of(s);
                }
            }
        }

        return scenarios.isEmpty() ? Optional.empty() : Optional.of(scenarios.get(0));
    }

    public String getMetricsForService(String serviceName) {
        Optional<SimulationScenario> match = findBestMatch(serviceName);
        if (match.isPresent() && match.get().prometheusMetrics() != null) {
            return match.get().prometheusMetrics().toPrettyString();
        }
        return "{\"service\": \"" + serviceName + "\", \"status\": \"NO_SIMULATED_METRICS\"}";
    }

    public String getLogsForService(String serviceName) {
        Optional<SimulationScenario> match = findBestMatch(serviceName);
        if (match.isPresent() && match.get().lokiLogs() != null) {
            return String.join("\n", match.get().lokiLogs());
        }
        return "[INFO] [" + serviceName + "] No error logs found.";
    }

    public String getDatabaseMetricsForService(String serviceName) {
        Optional<SimulationScenario> match = findBestMatch(serviceName);
        if (match.isPresent() && match.get().databaseMetrics() != null) {
            return match.get().databaseMetrics().toPrettyString();
        }
        return "{\"service\": \"" + serviceName + "\", \"databaseConfigured\": false}";
    }

    public String getCommitsForService(String serviceName) {  
        Optional<SimulationScenario> match = findBestMatch(serviceName);
        if (match.isPresent() && match.get().gitCommits() != null && !match.get().gitCommits().isEmpty()) {
            try {
                return OBJECT_MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(match.get().gitCommits());
            } catch (Exception e) {
                log.warn("Failed to serialize git commits", e);
            }
        }
        return "[]";
    }

    public String getCommitDiffForService(String serviceName, String commitHash) {
        Optional<SimulationScenario> match = findBestMatch(serviceName);
        if (match.isPresent() && match.get().gitCommits() != null) {
            for (GitCommitInfo c : match.get().gitCommits()) {
                if (commitHash == null || commitHash.isBlank() || c.commitHash().equalsIgnoreCase(commitHash)) {
                    return c.diff() != null && !c.diff().isBlank() ? c.diff() : "No diff available for commit " + c.commitHash();
                }
            }
        }
        return "Commit not found: " + commitHash;
    }

    public List<SimulationScenario> getAllScenarios() {
        return List.copyOf(scenarios);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record GitCommitInfo(
            String commitHash,
            String author,
            String timestamp,
            String message,
            String diff) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SimulationScenario(
            String id,
            String serviceName,
            List<String> triggerKeywords,
            String incidentTitle,
            String exceptionClass,
            String exceptionMessage,
            JsonNode prometheusMetrics,
            List<String> lokiLogs,
            JsonNode databaseMetrics,
            List<GitCommitInfo> gitCommits) {
    }
}
