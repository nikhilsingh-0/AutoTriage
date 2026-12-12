# AutoTriage

AutoTriage is an autonomous SRE incident investigation engine built with **Java 21**, **Spring Boot 4**, **Spring AI 2.0**, **PostgreSQL**, **Kafka**, **Prometheus / Alertmanager**, and **Loki**.

When a production alert fires, AutoTriage ingests the Alertmanager webhook, deduplicates active incidents by alert fingerprint, streams the incident through Kafka, runs a step-bounded AI tool-calling investigation (`MAX_STEPS = 8`) across metrics, database connection pools, logs, and runbooks, and computes a deterministic confidence score backed by an auditable investigation timeline.

---

## Architecture

```text
Simulator Services (order-service, payment-service)
        │
        ├── Metrics ──▶ Prometheus ──▶ Alertmanager ──▶ POST /api/v1/alerts
        │                                                       │
        └── Logs    ──▶ Promtail ──▶ Loki                      ▼
                                                     AlertIngestionService
                                                     (Fingerprint Dedup + Postgres)
                                                        │               ▲
                                       AFTER_COMMIT     │               │ Poll DETECTED > 30s
                                      (attempt = 1)     ▼               │ (every 15s)
                                                     Kafka ◀──── StaleIncidentSweeper
                                               (incident.detected)  (via SchedulerConfig)
                                                        │
                                                        ▼
                                                     InvestigationConsumer
                                                     (Idempotency Guard)
                                                        │
                                                        ▼
                                                     AgentOrchestrator (Spring AI)
                                                     ├─ ToolInterceptor (MAX_STEPS=8, DB audit)
                                                     ├─ MetricsTool (Prometheus / simulation)
                                                     ├─ DbPoolTool (HikariCP / simulation)
                                                     ├─ LogsTool (Loki, 1200-char cap)
                                                     ├─ KnowledgeBaseTool (runbooks & decoys)
                                                     └─ ConfidenceCalculator (deterministic)
                                                        │
                                                        ▼
                                                     Web Console (http://localhost:8080)
```

### Scheduled Recovery Flow (`SchedulerConfig`)

`SchedulerConfig` (`@Configuration`, `@EnableScheduling`) enables Spring's task scheduler for `StaleIncidentSweeper`, providing a dual-write backup path so incidents are never stranded in `DETECTED` if the initial Kafka publish fails:

```text
POST /api/v1/alerts (firing)
        │
        ▼
AlertIngestionService ──▶ PostgreSQL (incident.status = DETECTED)
        │
        │ IncidentDetectedDomainEvent (AFTER_COMMIT)
        ▼
KafkaEventProducer.publish(attempt = 1)
        │
        ├──[Kafka OK]──────────────────────────────▶ Kafka (incident.detected)
        │                                              ▲         │
        └──[Kafka Failure]                             │         ▼
                │                          Republish   │   InvestigationConsumer
                ▼                         (attempt = 2)│   • Discards if status != DETECTED
   Incident stays DETECTED in Postgres                 │   • Else: DETECTED ─▶ INVESTIGATING ─▶ DIAGNOSED
                │                                      │
                ▼                                      │
   SchedulerConfig (@EnableScheduling)                 │
     └─▶ StaleIncidentSweeper.sweep()                 │
         • Runs every 15s (fixed-delay-ms)             │
         • Finds DETECTED older than 30s ──────────────┘
```

### Key Engineering Features
- **Alert Deduplication & Lifecycle (`AlertIngestionService`):** Deduplicates repeated `firing` webhooks by `alert_fingerprint` and resolves incidents on `resolved` webhooks (`DETECTED` → `INVESTIGATING` → `DIAGNOSED` → `RESOLVED`).
- **Event-Driven Investigation (`KafkaEventProducer` / `InvestigationConsumer` / `StaleIncidentSweeper`):** Decouples webhook ingestion (`HTTP 202`) from AI execution with an idempotent consumer guard and a scheduled recovery sweeper for stranded `DETECTED` incidents.
- **Bounded & Auditable Tool Loop (`ToolInterceptor`):** Caps LLM tool invocations at `8` steps per incident and persists every `tool_name`, `tool_input`, and `tool_output` to `investigation_step`.
- **Token-Protected Log Search (`LogsTool`):** Deduplicates error lines, collapses repetitive framework stack frames, and caps output at `1,200` characters.
- **Deterministic Confidence Scoring (`ConfidenceCalculator`):** Strips confidence generation from the LLM and computes `HIGH` / `MEDIUM` / `LOW` / `INCONCLUSIVE` from corroborating signals, contradictions, and rejected decoy hypotheses (e.g., Decoy Postmortem #042).

---

## Prerequisites

- **Java 21** (Maven Wrapper `./mvnw` / `.\mvnw.cmd` included)
- **Docker & Docker Compose**
- **OpenAI-compatible LLM API** configured via `BASE_URL`, `API_KEY`, and `AI_MODEL`

---

## Quick Start

### 1. Build Packages

```powershell
.\mvnw.cmd clean package -DskipTests
```

### 2. Set AI Configuration and Start the Stack

```powershell
$env:BASE_URL="https://integrate.api.nvidia.com/v1"   # or your OpenAI-compatible endpoint
$env:API_KEY="your-api-key"
$env:AI_MODEL="your-model-name"
docker compose up --build
```

### 3. Open the UI & Endpoints

| Service | URL | Notes |
| :--- | :--- | :--- |
| **AutoTriage Console & API** | `http://localhost:8080` | Live incident console (`static/index.html`) |
| **Order Simulator** | `http://localhost:8081` | Upstream caller (`POST /orders`) |
| **Payment Simulator** | `http://localhost:8082` | Downstream service with PostgreSQL & chaos API |
| **Prometheus** | `http://localhost:9090` | Metrics & alert rules |
| **Alertmanager** | `http://localhost:9093` | Routes firing/resolved alerts to AutoTriage |
| **Loki** | `http://localhost:3100` | Aggregated structured logs (via Promtail) |
| **Grafana** | `http://localhost:3000` | Dashboards (`admin` / `admin`) |

---

## Chaos Testing & Demo Scenarios

Run an end-to-end chaos scenario (injects fault into `payment-service`, fires an Alertmanager webhook, polls until `DIAGNOSED`, and prints the RCA and step timeline):

```powershell
.\scripts\trigger-chaos.ps1 -Scenario DB_POOL_EXHAUSTION
```

Supported scenarios:
- `DB_POOL_EXHAUSTION` — HikariCP connection pool starvation (`50/50` active, pending threads)
- `BAD_DEPLOY_REGRESSION` — Simulated N+1 JPA query latency regression
- `DOWNSTREAM_TIMEOUT` — 5000ms downstream delay causing upstream `504` timeouts
- `AUTH_CONFIG_ROTATION_FAULT` — HTTP `401` surge from mismatched gateway credentials
- `NORMAL` — Reset `payment-service` back to healthy operation

You can also toggle failure modes directly on `payment-service`:

```powershell
.\scripts\set-failure-mode.ps1 -Scenario DB_POOL_EXHAUSTION
.\scripts\set-failure-mode.ps1 -Scenario NORMAL
```

---

## API Reference

- **Ingest Alertmanager Webhook:** `POST /api/v1/alerts` (`202 Accepted` for firing, `200 OK` for resolved)
- **List / Filter Incidents:** `GET /api/v1/incidents?service=payment-service&status=DIAGNOSED&severity=critical`
- **Get Incident:** `GET /api/v1/incidents/{id}`
- **Get Investigation Timeline:** `GET /api/v1/incidents/{id}/timeline`
- **Get Structured Diagnosis:** `GET /api/v1/incidents/{id}/diagnosis`
- **SRE Assistant Chat:** `POST /api/v1/chat`

---

## Running Tests

Run the full test suite (requires Docker Desktop running for PostgreSQL Testcontainers):

```powershell
.\mvnw.cmd test
```

> **Note:** PostgreSQL Testcontainers integration tests (`AlertIngestionIntegrationTest`) require a running Docker daemon—`.\mvnw.cmd test` will fail on `AlertIngestionIntegrationTest` if Docker is stopped. (`AutoTriageEvalHarnessTest` is skipped automatically unless `API_KEY` is set.) To run unit tests without Docker, filter with `-Dtest`, e.g.:
>
> ```powershell
> .\mvnw.cmd test "-Dtest=AlertIngestionServiceTest,AgentOrchestratorTest" -pl autotriage-service
> ```

---

## Repository Layout

```text
autotriage-service/         Core Spring Boot + Spring AI triage backend & web console
simulator/order-service/    Simulated upstream microservice
simulator/payment-service/  Simulated downstream microservice with chaos endpoints & Postgres
observability/              Prometheus, Alertmanager, Loki, Promtail, and Grafana configs
docker/                     Shared Spring Boot Dockerfile and Postgres init SQL
scripts/                    Chaos injection, failure-mode, and k6 load-test scripts
compose.yml                 Full local infrastructure and application stack
```
