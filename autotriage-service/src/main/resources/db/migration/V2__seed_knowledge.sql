-- ============================================================================
-- Seed Data: Knowledge Documents (Runbooks and Decoy Postmortem #042)
-- ============================================================================

-- 1. Decoy Postmortem #042: CPU Throttling Outage
INSERT INTO knowledge_document (title, doc_type, content, metadata)
VALUES (
    'Postmortem #042 - Payment Service CPU Throttling Outage',
    'POSTMORTEM',
    '# Postmortem #042: Payment Service CPU Throttling Outage

**Date:** 2026-03-15  
**Affected Service:** payment-service  
**Severity:** CRITICAL  
**Symptoms:** Rapid spike in HTTP 500/504 errors on /payments, severe p95 latency degradation (>4000ms), thread starvation.  
**Root Cause:** The container CPU quota was saturated due to unoptimized TLS handshake cryptographic routines under peak load. CPU utilization exceeded 95%, causing CFS throttling.  
**Resolution:** Scaled container CPU limit from 1.0 to 4.0 cores and enabled hardware-accelerated AES-GCM cipher suites.  
**Diagnostic Signature:** payment-service CPU utilization sustained >90% alongside elevated latency and thread pool contention. If CPU utilization is normal (<50%), this postmortem is NOT applicable.',
    '{"service": "payment-service", "incident_id": "INC-042", "severity": "CRITICAL", "tags": ["cpu", "throttling", "payment-service", "decoy"]}'
);

-- 2. Runbook: HikariCP Database Connection Pool Exhaustion
INSERT INTO knowledge_document (title, doc_type, content, metadata)
VALUES (
    'Runbook: HikariCP Database Connection Pool Exhaustion',
    'RUNBOOK',
    '# Runbook: HikariCP Database Connection Pool Exhaustion

**Applies to:** payment-service, order-service  
**Symptoms:** HTTP 500 errors on endpoints performing database transactions. Application logs emit `SQLTransientConnectionException: HikariPool-1 - Connection is not available, request timed out after 30000ms` or `ConnectionTimeoutException`.  
**Telemetry Signature:**
- Prometheus `hikaricp_connections_active` reaches `hikaricp_connections_max` (10/10).
- `hikaricp_connections_pending` > 0 (threads waiting for pooled connections).
- Host CPU and JVM heap memory remain within normal baseline ranges (<50%).
**Investigation Steps:**
1. Check database pool metrics: verify `active` vs `max` and `pending` connection requests.
2. Query Loki logs for `Connection acquisition timeout` or `SQLTransientConnectionException`.
3. Inspect database server for long-running uncommitted queries (e.g., `SELECT pg_sleep(...)`).
**Remediation:**
1. Identify and terminate hanging database sessions holding idle transactions.
2. Temporarily increase HikariCP `maximum-pool-size` (e.g. from 10 to 25).
3. If caused by a downstream dependency delay inside an open transaction, fix transaction boundaries.',
    '{"service": "payment-service", "tags": ["database", "hikaricp", "connection-pool", "starvation", "runbook"]}'
);

-- 3. Runbook: Bad Deployment Code Regression (N+1 Query Pattern)
INSERT INTO knowledge_document (title, doc_type, content, metadata)
VALUES (
    'Runbook: Bad Deployment Code Regression',
    'RUNBOOK',
    '# Runbook: Bad Deployment Code Regression

**Applies to:** payment-service, order-service  
**Symptoms:** Sudden degradation in p95/p99 latency (e.g. spiking from ~45ms baseline to >3000ms) immediately following a recent deployment.  
**Telemetry Signature:**
- Service deployment logged in `service_deployment` registry within the last 2 hours (e.g., version v2.1.0).
- Elevated database CPU and connection hold duration due to unindexed sequential N+1 query execution.
- No infrastructure failure or database connection starvation; latency is isolated to recently changed endpoint.
**Investigation Steps:**
1. Query `service_deployment` table for recent release events and commit SHAs.
2. Cross-reference deployment timestamp with latency telemetry curves in Prometheus.
3. Inspect Git commit diffs for missing database indexes or sequential JPA query loops.
**Remediation:**
1. Trigger immediate rollback deployment to the preceding stable version (e.g. rollback to v2.0.4).
2. Verify rollback restores p95 response time to baseline.
3. Deploy index or batch query fix in subsequent release.',
    '{"service": "payment-service", "tags": ["deployment", "regression", "latency", "n+1-query", "runbook"]}'
);

-- 4. Runbook: Downstream Dependency Latency and Timeout
INSERT INTO knowledge_document (title, doc_type, content, metadata)
VALUES (
    'Runbook: Downstream Dependency Latency and Timeout',
    'RUNBOOK',
    '# Runbook: Downstream Dependency Latency and Timeout

**Applies to:** order-service, payment-service  
**Symptoms:** Upstream service (`order-service`) responds with HTTP 504 Gateway Timeout or `SocketTimeoutException`.  
**Telemetry Signature:**
- Upstream logs emit `Payment request failed with status 504` or read timeout.
- Correlated distributed trace shows a 5000ms span in the downstream `payment-service` handler.
- Both services show normal CPU and memory utilization.
**Investigation Steps:**
1. Extract `traceId` from the upstream error log.
2. Query downstream logs using trace ID filter `{traceId="..."}` to correlate execution timeline.
3. Check external gateway latency and upstream HTTP client read timeout settings.
**Remediation:**
1. Investigate downstream external payment partner or upstream circuit breaker configuration.
2. Configure appropriate retry backoff and circuit breaker thresholds.',
    '{"service": "order-service", "tags": ["downstream", "timeout", "latency", "socket-timeout", "runbook"]}'
);

-- 5. Runbook: Payment Gateway Authentication & Credential Rotation Failure
INSERT INTO knowledge_document (title, doc_type, content, metadata)
VALUES (
    'Runbook: Payment Gateway Authentication Failure',
    'RUNBOOK',
    '# Runbook: Payment Gateway Authentication Failure

**Applies to:** payment-service  
**Symptoms:** Immediate surge in HTTP 401 Unauthorized or HTTP 500 error rates on payment authorization endpoints.  
**Telemetry Signature:**
- Application logs show `PaymentGatewayAuthException: Invalid merchant private key` or signature verification failure.
- Database connection pool is idle (active=0) because requests abort before database interaction.
- Correlates with automated secret rotation schedule or KMS credential renewal.
**Investigation Steps:**
1. Query Loki logs for `PaymentGatewayAuthException` or authentication failures.
2. Check credential store / Vault synchronization status for merchant private keys.
**Remediation:**
1. Re-sync rotated private key in application secret manager or vault.
2. Trigger configuration reload or rolling pod restart with correct credentials.',
    '{"service": "payment-service", "tags": ["auth", "credentials", "vault", "secret-rotation", "runbook"]}'
);

-- ============================================================================
-- Seed Data: Service Deployments (Baseline historical deployments)
-- ============================================================================
INSERT INTO service_deployment (service, version, deployed_at, git_commit_sha, change_summary)
VALUES ('payment-service', 'v2.0.4', NOW() - INTERVAL '24' HOUR, 'f8e7d6c', 'Stable release of payment processing engine');

INSERT INTO service_deployment (service, version, deployed_at, git_commit_sha, change_summary)
VALUES ('order-service', 'v1.2.0', NOW() - INTERVAL '48' HOUR, 'b2c3d4e', 'Order fulfillment with distributed trace propagation');
