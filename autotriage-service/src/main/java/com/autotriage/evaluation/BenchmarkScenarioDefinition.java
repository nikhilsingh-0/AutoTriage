package com.autotriage.evaluation;

/**
 * Metadata definition for a Phase 9 evaluation benchmark scenario.
 */
public record BenchmarkScenarioDefinition(
        String id,
        String displayName,
        String scenarioFile,
        String serviceName,
        String incidentTitle,
        String severity,
        String groundTruthRootCause,
        String groundTruthKeyword,
        String decoyKeyword,
        long baselineTokens,
        double baselineTtdSeconds
) {
    public static BenchmarkScenarioDefinition dbPoolExhaustion() {
        return new BenchmarkScenarioDefinition(
                "scenario_db_pool_exhaustion",
                "DB Pool Starvation",
                "benchmarks/scenarios/scenario_db_pool_exhaustion.json",
                "payment-service",
                "Payment service high latency and database connection acquisition timeout",
                "critical",
                "HikariCP Database Connection Pool Exhaustion",
                "HikariCP",
                "042",
                3420L,
                12.4
        );
    }

    public static BenchmarkScenarioDefinition badDeployment() {
        return new BenchmarkScenarioDefinition(
                "scenario_bad_deployment",
                "Bad Deployment (N+1)",
                "benchmarks/scenarios/scenario_bad_deployment.json",
                "payment-service",
                "Payment service high latency degradation following v2.1.0 deployment",
                "critical",
                "Bad Deployment Code Regression (v2.1.0) - Unindexed JPA N+1 Query",
                "v2.1.0",
                null,
                2980L,
                11.2
        );
    }

    public static BenchmarkScenarioDefinition downstreamTimeout() {
        return new BenchmarkScenarioDefinition(
                "scenario_downstream_timeout",
                "Downstream Timeout",
                "benchmarks/scenarios/scenario_downstream_timeout.json",
                "order-service",
                "Order service cascading failure due to downstream payment-service Read Timeout",
                "critical",
                "Downstream Dependency Latency and Timeout on payment-service",
                "downstream",
                "database",
                3750L,
                13.8
        );
    }

    public static BenchmarkScenarioDefinition authFailure() {
        return new BenchmarkScenarioDefinition(
                "scenario_auth_failure",
                "Auth Key Rotation",
                "benchmarks/scenarios/scenario_auth_failure.json",
                "payment-service",
                "Payment service HTTP 401 surge due to credential rotation failure",
                "critical",
                "Payment Gateway Authentication and Credential Rotation Failure",
                "Authentication",
                null,
                2450L,
                9.8
        );
    }
}
