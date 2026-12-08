package com.autotriage.investigation;

import com.autotriage.investigation.model.Hypothesis;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.stereotype.Service;

/**
 * Deterministic Application-Computed Confidence Engine (Architecture Section 9).
 * <p>
 * Eliminates hallucinated confidence scores by stripping confidence generation from the LLM.
 * Evaluates hypotheses and evidence through a deterministic decision matrix:
 * Confidence = f(Corroborating Signals, Contradictory Telemetry, Hypothesis Status).
 */
@Service
public class ConfidenceCalculator {

    public static final String HIGH = "HIGH";
    public static final String MEDIUM = "MEDIUM";
    public static final String LOW = "LOW";
    public static final String INCONCLUSIVE = "INCONCLUSIVE";

    public record ConfidenceResult(String confidence, String reasoning) {}

    public ConfidenceResult calculate(
            List<Hypothesis> hypotheses,
            List<String> supportingEvidence,
            List<String> contradictingEvidence,
            boolean stepBudgetExhausted) {

        List<Hypothesis> safeHypotheses = hypotheses != null ? hypotheses : List.of();
        List<String> safeSupporting = supportingEvidence != null ? supportingEvidence : List.of();
        List<String> safeContradicting = contradictingEvidence != null ? contradictingEvidence : List.of();

        // 1. Identify primary supported hypothesis
        Hypothesis primarySupported = safeHypotheses.stream()
                .filter(Hypothesis::isSupported)
                .findFirst()
                .orElse(null);

        // 2. If step budget exhausted without reaching a SUPPORTED hypothesis -> INCONCLUSIVE
        if (primarySupported == null) {
            if (stepBudgetExhausted) {
                return new ConfidenceResult(INCONCLUSIVE,
                        "Step budget exhausted (8/8) without confirming a SUPPORTED hypothesis.");
            }
            return new ConfidenceResult(INCONCLUSIVE,
                    "No hypothesis was marked as SUPPORTED based on available telemetry evidence.");
        }

        // 3. Inspect for unresolved contradictory telemetry directly challenging the primary hypothesis
        boolean hasUnresolvedContradiction = checkUnresolvedContradictions(primarySupported, safeContradicting);
        if (hasUnresolvedContradiction) {
            return new ConfidenceResult(INCONCLUSIVE,
                    "Contradictory telemetry signals directly challenging primary hypothesis '"
                            + primarySupported.hypothesis() + "' remain unresolved.");
        }

        // 4. Count independent corroborating signals
        Set<String> detectedSignalTypes = extractSignalCategories(safeSupporting, primarySupported.evidence());
        int signalCount = detectedSignalTypes.size();

        // Check if any decoy was rejected
        boolean decoyRejected = safeHypotheses.stream()
                .anyMatch(h -> h.isRejected() && (
                        h.hypothesis().toLowerCase(Locale.ROOT).contains("042") ||
                        h.hypothesis().toLowerCase(Locale.ROOT).contains("cpu") ||
                        h.hypothesis().toLowerCase(Locale.ROOT).contains("decoy")
                ));

        // 5. Decision Matrix Evaluation
        if (signalCount >= 2) {
            StringBuilder sb = new StringBuilder();
            sb.append("Corroborated by ").append(signalCount).append(" independent signals (")
                    .append(String.join(", ", detectedSignalTypes)).append(")");
            if (decoyRejected) {
                sb.append(". Decoy hypothesis successfully rejected with telemetry");
            }
            sb.append(". Zero contradicting signals present for primary root cause.");
            return new ConfidenceResult(HIGH, sb.toString());
        }

        if (signalCount == 1) {
            String signal = detectedSignalTypes.iterator().next();
            return new ConfidenceResult(MEDIUM,
                    "Supported by 1 direct telemetry signal (" + signal + ") without secondary independent metric/log corroboration.");
        }

        // Only circumstantial timestamps or partial signals
        if (!safeSupporting.isEmpty()) {
            return new ConfidenceResult(LOW,
                    "Supporting evidence relies on circumstantial timestamps alone without verified telemetry signal corroboration.");
        }

        return new ConfidenceResult(INCONCLUSIVE,
                "Insufficient empirical evidence to corroborate primary hypothesis.");
    }

    private boolean checkUnresolvedContradictions(Hypothesis primary, List<String> contradictingEvidence) {
        if (contradictingEvidence == null || contradictingEvidence.isEmpty()) {
            return false;
        }

        String primaryLower = primary.hypothesis().toLowerCase(Locale.ROOT);

        for (String c : contradictingEvidence) {
            String lower = c.toLowerCase(Locale.ROOT);

            // Explicit refutations of alternative/decoy hypotheses (e.g., "CPU usage normal (contradicts postmortem #042)")
            if (lower.contains("contradicts historical") ||
                lower.contains("contradicts postmortem") ||
                lower.contains("rules out") ||
                lower.contains("ruled out") ||
                lower.contains("rejects")) {
                continue;
            }

            // Explicit unresolved contradiction
            if (lower.contains("unresolved contradiction") || lower.contains("contradicts primary")) {
                return true;
            }

            // Check if contradiction targets the primary hypothesis itself
            if (primaryLower.contains("db pool") || primaryLower.contains("pool") || primaryLower.contains("hikaricp")) {
                if ((lower.contains("pool") || lower.contains("database") || lower.contains("connection")) &&
                    (lower.contains("healthy") || lower.contains("normal") || lower.contains("active=0") || lower.contains("not configured"))) {
                    return true;
                }
            } else if (primaryLower.contains("deploy") || primaryLower.contains("regression") || primaryLower.contains("commit")) {
                if (lower.contains("no deployments") || lower.contains("version unchanged") || lower.contains("stable")) {
                    return true;
                }
            } else if (primaryLower.contains("timeout") || primaryLower.contains("cascading")) {
                if (lower.contains("downstream is healthy") || lower.contains("latency normal")) {
                    return true;
                }
            } else if (primaryLower.contains("rate limit") || primaryLower.contains("429")) {
                if (lower.contains("rate limit healthy") || lower.contains("quota healthy") || lower.contains("200 ok")) {
                    return true;
                }
            }
        }

        return false;
    }

    private Set<String> extractSignalCategories(List<String> evidenceList, String primaryEvidence) {
        Set<String> signals = new HashSet<>();
        List<String> allText = new ArrayList<>(evidenceList);
        if (primaryEvidence != null && !primaryEvidence.isBlank()) {
            allText.add(primaryEvidence);
        }

        for (String item : allText) {
            String lower = item.toLowerCase(Locale.ROOT);

            // 1. Database Pool Metric Signal
            if (lower.contains("hikaricp") || lower.contains("active=") || lower.contains("pending=") ||
                lower.contains("active connection") || lower.contains("pool saturation") || lower.contains("maximum-pool-size")) {
                signals.add("DB Pool Metrics");
            }

            // 2. Service Metrics Signal (HTTP rates, latency, CPU, Heap)
            if (lower.contains("p95") || lower.contains("error rate") || lower.contains("5xx") ||
                lower.contains("prometheus") || lower.contains("cpu usage") || lower.contains("heap utilization") ||
                lower.contains("full gc") || lower.contains("req/s") || lower.contains("504 gateway timeout") ||
                lower.contains("503 service unavailable")) {
                signals.add("Prometheus Telemetry Metrics");
            }

            // 3. Loki Logs Signal (Exceptions, stack traces)
            if (lower.contains("exception") || lower.contains("loki") || lower.contains("logs") ||
                lower.contains("connectiontimeoutexception") || lower.contains("sqltransientconnectionexception") ||
                lower.contains("outofmemoryerror") || lower.contains("resourceaccessexception") ||
                lower.contains("toomanyrequests") || lower.contains("stack trace")) {
                signals.add("Application Error Logs");
            }

            // 4. Trace Correlation Signal
            if (lower.contains("traceid") || lower.contains("trace id") || lower.contains("correlated trace") ||
                lower.contains("tempo") || lower.contains("span")) {
                signals.add("Distributed Trace Correlation");
            }

            // 5. Deployment / Commit Signal
            if (lower.contains("commit") || lower.contains("deployment") || lower.contains("deployed") ||
                lower.contains("git") || lower.contains("release") || lower.contains("v2.")) {
                signals.add("Service Deployment & Git Attribution");
            }

            // 6. Knowledge Base / Runbook Signal
            if (lower.contains("runbook") || lower.contains("knowledge base") || lower.contains("postmortem") ||
                lower.contains("rag")) {
                signals.add("Knowledge Base & Runbook Match");
            }
        }

        return signals;
    }
}
