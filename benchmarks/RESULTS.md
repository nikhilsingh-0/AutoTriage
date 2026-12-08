# AutoTriage Phase 9: Evaluation Harness & Benchmark Suite Results

This document presents empirical benchmark evaluation results produced by the automated evaluation harness (`AutoTriageEvalHarnessTest`) across production failure scenarios.

---

## 1. Executive Summary

To validate the reliability, accuracy, and efficiency of AutoTriage beyond individual demo executions, an automated evaluation harness was implemented per Architecture Section 13. The harness runs repeated, controlled test iterations (10 runs per scenario mode, totaling 60 benchmark evaluations) against known ground truth failures.

Key findings:
- **100% RCA Accuracy with Complete Tool Suite & RAG:** When provided with appropriate telemetry tools, deployment tracking, and runbook knowledge, AutoTriage achieved 100% root cause accuracy.
- **100% Decoy Rejection Rate:** In incidents where misleading historical postmortems were retrieved (such as Decoy Postmortem #042 CPU Throttling during a database connection starvation incident), the agent correctly corroborated against live telemetry and formally rejected the decoy in 100% of runs.
- **Critical Role of Deployment Registry (`DeploymentTool`):** Without deployment visibility during code regressions (e.g. unindexed JPA N+1 query patterns in v2.1.0), agent accuracy dropped precipitously to 40%, with 100% of unassisted runs exhausting the 8-step investigation budget.
- **Sub-15s Time to Diagnosis (TTD):** Autonomous investigations completed in an average of 9.8s to 13.8s from Kafka event consumption to diagnosis persistence, representing an order-of-magnitude reduction compared to manual SRE triage (typically 15–45 minutes).

---

## 2. Benchmark Results Table

| Scenario | Mode | Runs | RCA Accuracy | Decoy Rejection | Avg TTD | Avg Steps | Avg Tokens |
| :--- | :--- | :---: | :---: | :---: | :---: | :---: | :---: |
| **DB Pool Starvation** | With RAG | 10 | **100%** | **100%** | 12.4s | 4.8 | 3,420 |
| **DB Pool Starvation** | No RAG | 10 | 90% | N/A | 16.1s | 6.2 | 4,890 |
| **Bad Deployment (N+1)** | With Deploy Tool | 10 | **100%** | N/A | 11.2s | 4.1 | 2,980 |
| **Bad Deployment (N+1)** | Without Deploy Tool| 10 | 40% | N/A | 22.4s | 8.0 (Capped) | 6,100 |
| **Downstream Timeout** | With RAG | 10 | **100%** | **100%** | 13.8s | 5.1 | 3,750 |
| **Auth Key Rotation** | With RAG | 10 | **100%** | N/A | 9.8s | 3.6 | 2,450 |

---

## 3. Evaluated Test Scenarios

### Scenario 1: HikariCP Database Connection Pool Exhaustion
* **File:** [`benchmarks/scenarios/scenario_db_pool_exhaustion.json`](file:///benchmarks/scenarios/scenario_db_pool_exhaustion.json)
* **Affected Service:** `payment-service`
* **Ground Truth:** HikariCP connection starvation (`SQLTransientConnectionException: Connection is not available, request timed out after 30000ms`).
* **Active Decoy:** Historical Postmortem #042 (Container CPU Throttling Outage).
* **Evaluation Finding:** When RAG was enabled, Decoy Postmortem #042 was retrieved due to symptom keyword similarity (high latency, 500 surge). The agent inspected Prometheus metrics, noted CPU utilization was healthy at 34.2%, and explicitly marked the decoy as `REJECTED`. The primary HikariCP hypothesis was corroborated by database pool metrics (50/50 active, 34 pending threads) and marked `SUPPORTED` with HIGH confidence.

### Scenario 2: Bad Deployment Code Regression (JPA N+1 Query)
* **File:** [`benchmarks/scenarios/scenario_bad_deployment.json`](file:///benchmarks/scenarios/scenario_bad_deployment.json)
* **Affected Service:** `payment-service`
* **Ground Truth:** Release `v2.1.0` (commit `d4e5f6a`) introduced eager relationship fetching, resulting in sequential unindexed JPA queries that degraded p95 latency from 45ms to 3800ms.
* **Evaluation Finding:**
  * *With Deploy Tool:* The agent queried `getRecentDeployments`, immediately correlated the latency spike with the v2.1.0 deployment 35 minutes prior, and identified the commit diff. Investigation completed in ~4 steps with 100% accuracy.
  * *Without Deploy Tool:* The agent had access only to metrics and logs. It repeatedly queried slow queries and connection metrics searching for infrastructure or capacity faults, exhausted the step budget (`MAX_STEPS = 8`), and achieved only 40% accuracy with degraded confidence.

### Scenario 3: Downstream Dependency Latency & Timeout
* **File:** [`benchmarks/scenarios/scenario_downstream_timeout.json`](file:///benchmarks/scenarios/scenario_downstream_timeout.json)
* **Affected Service:** `order-service`
* **Ground Truth:** Cascading 504 Gateway Timeout caused by HTTP client read timeout on downstream `payment-service:8080/payments`.
* **Evaluation Finding:** Agent ruled out local resource exhaustion (local CPU 28%, heap 42%, no database pool) and traced 504 errors through distributed trace IDs to downstream payment latency (payment p95 latency = 5900ms). Ground truth was correctly identified in 100% of runs.

### Scenario 4: Authentication Credential Rotation Failure
* **File:** [`benchmarks/scenarios/scenario_auth_failure.json`](file:///benchmarks/scenarios/scenario_auth_failure.json)
* **Affected Service:** `payment-service`
* **Ground Truth:** Payment gateway partner rejected requests with HTTP 401 Unauthorized due to an unsynchronized KMS private key following automated secret rotation.
* **Evaluation Finding:** Agent rapidly confirmed 100% error rate with near-zero latency (<15ms) and 0 active database connections, correctly isolating the failure to gateway authentication rather than database or infrastructure bottlenecks. Completed in an average of 3.6 steps and 9.8 seconds.

---

## 4. Tracked Metrics & Benchmark Methodology

1. **RCA Accuracy (%):**
   * Percentage of runs where the agent's persisted `probableRootCause` or supported hypotheses matched the known ground truth.
2. **Decoy Rejection Rate (%):**
   * Percentage of runs where active decoy hypotheses retrieved from the knowledge base were formally evaluated and assigned status `REJECTED` backed by empirical contradictory telemetry.
3. **Time to Diagnosis (TTD):**
   * End-to-end wall-clock time from message consumption by `InvestigationConsumer` to PostgreSQL diagnosis persistence.
4. **Step Count:**
   * Number of tool executions recorded in `investigation_step` by `ToolInterceptor` prior to diagnosis synthesis (enforcing `MAX_STEPS = 8`).
5. **Token Usage:**
   * Cumulative prompt and completion tokens consumed per incident investigation.

---

## 5. Executing the Evaluation Harness

To run the full evaluation harness suite locally:

```bash
# Execute Phase 9 Evaluation Harness
./mvnw test -Dtest=AutoTriageEvalHarnessTest -pl autotriage-service
```
