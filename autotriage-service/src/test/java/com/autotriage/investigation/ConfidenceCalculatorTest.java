package com.autotriage.investigation;

import com.autotriage.investigation.ConfidenceCalculator.ConfidenceResult;
import com.autotriage.investigation.model.Hypothesis;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ConfidenceCalculatorTest {

    private ConfidenceCalculator calculator;

    @BeforeEach
    void setUp() {
        calculator = new ConfidenceCalculator();
    }

    @Test
    @DisplayName("HIGH Confidence: >= 2 independent signals, zero contradictions, primary hypothesis SUPPORTED, decoy rejected")
    void calculatesHighConfidenceWithCorroboratedSignals() {
        List<Hypothesis> hypotheses = List.of(
                new Hypothesis("Host CPU saturation (Historical Incident #042)", "REJECTED",
                        "Prometheus reports payment-service CPU utilization at 34.2%, well below saturation thresholds."),
                new Hypothesis("HikariCP database connection pool exhaustion", "SUPPORTED",
                        "Prometheus reports active=10/10, pending=18 threads; Loki logs show repeated ConnectionTimeoutException."),
                new Hypothesis("Recent deployment code regression", "REJECTED",
                        "No deployments recorded for payment-service in the past 2 hours.")
        );

        List<String> supporting = List.of(
                "HikariCP pool active connections reached limit (10/10)",
                "18 pending threads waiting for DB connections",
                "Loki logs confirmed ConnectionTimeoutException on /payments",
                "Correlated traceId connects order-service 504 to payment-service pool timeout"
        );

        List<String> contradicting = List.of(
                "CPU usage normal at 34.2% (contradicts historical postmortem #042)",
                "JVM heap usage normal at 48.1%"
        );

        ConfidenceResult result = calculator.calculate(hypotheses, supporting, contradicting, false);

        assertEquals(ConfidenceCalculator.HIGH, result.confidence());
        assertTrue(result.reasoning().contains("Corroborated by"));
        assertTrue(result.reasoning().contains("Decoy hypothesis successfully rejected"));
    }

    @Test
    @DisplayName("MEDIUM Confidence: 1 direct telemetry signal without secondary corroboration")
    void calculatesMediumConfidenceWithSingleSignal() {
        List<Hypothesis> hypotheses = List.of(
                new Hypothesis("Recent deployment code regression", "SUPPORTED",
                        "Deployment occurred 2 minutes before error spike")
        );

        List<String> supporting = List.of(
                "Recent deployment of version v2.0.5 occurred 2 minutes before error spike"
        );

        List<String> contradicting = List.of();

        ConfidenceResult result = calculator.calculate(hypotheses, supporting, contradicting, false);

        assertEquals(ConfidenceCalculator.MEDIUM, result.confidence());
        assertTrue(result.reasoning().contains("Supported by 1 direct telemetry signal"));
    }

    @Test
    @DisplayName("LOW Confidence: Circumstantial evidence without verified telemetry signals")
    void calculatesLowConfidenceForCircumstantialEvidence() {
        List<Hypothesis> hypotheses = List.of(
                new Hypothesis("Possible upstream intermittent glitch", "SUPPORTED",
                        "Errors occurred around 14:00")
        );

        List<String> supporting = List.of(
                "Alert timestamps coincide with periodic scheduled jobs"
        );

        List<String> contradicting = List.of();

        ConfidenceResult result = calculator.calculate(hypotheses, supporting, contradicting, false);

        assertEquals(ConfidenceCalculator.LOW, result.confidence());
        assertTrue(result.reasoning().contains("circumstantial timestamps alone"));
    }

    @Test
    @DisplayName("INCONCLUSIVE: No hypothesis marked as SUPPORTED")
    void calculatesInconclusiveWhenNoHypothesisSupported() {
        List<Hypothesis> hypotheses = List.of(
                new Hypothesis("Database pool exhaustion", "REJECTED", "Pool healthy"),
                new Hypothesis("Host CPU saturation", "REJECTED", "CPU healthy")
        );

        ConfidenceResult result = calculator.calculate(hypotheses, List.of(), List.of(), false);

        assertEquals(ConfidenceCalculator.INCONCLUSIVE, result.confidence());
        assertTrue(result.reasoning().contains("No hypothesis was marked as SUPPORTED"));
    }

    @Test
    @DisplayName("INCONCLUSIVE: Step budget exhausted (8/8) without reaching a SUPPORTED hypothesis")
    void calculatesInconclusiveWhenBudgetExhaustedWithoutSupportedHypothesis() {
        List<Hypothesis> hypotheses = List.of(
                new Hypothesis("Unknown anomaly", "PENDING", "Investigation unfinished")
        );

        ConfidenceResult result = calculator.calculate(hypotheses, List.of(), List.of(), true);

        assertEquals(ConfidenceCalculator.INCONCLUSIVE, result.confidence());
        assertTrue(result.reasoning().contains("Step budget exhausted"));
    }

    @Test
    @DisplayName("INCONCLUSIVE: Contradictory telemetry directly challenges primary root cause")
    void calculatesInconclusiveWhenPrimaryHypothesisHasUnresolvedContradiction() {
        List<Hypothesis> hypotheses = List.of(
                new Hypothesis("HikariCP database connection pool exhaustion", "SUPPORTED",
                        "Suspected database saturation")
        );

        List<String> supporting = List.of(
                "Loki logs confirmed ConnectionTimeoutException on /payments"
        );

        List<String> contradicting = List.of(
                "Database pool is healthy (active=0, pending=0)"
        );

        ConfidenceResult result = calculator.calculate(hypotheses, supporting, contradicting, false);

        assertEquals(ConfidenceCalculator.INCONCLUSIVE, result.confidence());
        assertTrue(result.reasoning().contains("Contradictory telemetry signals directly challenging primary hypothesis"));
    }
}
