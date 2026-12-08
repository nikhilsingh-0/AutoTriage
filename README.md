# AutoTriage

AutoTriage is a production-style SRE incident investigation foundation built with Java 21, Spring Boot, and Spring AI. The current implementation covers phases 0 through 5 of `CODEX_IMPLEMENTATION_PLAN.md`: the AutoTriage backend, incident APIs, PostgreSQL persistence, a small production simulator, and local observability infrastructure.

AutoTriage does not perform autonomous remediation or AI-driven telemetry inspection yet. It stores incidents, exposes a development chat endpoint, and provides simulator telemetry that a human SRE can inspect manually.

## Prerequisites

- Java 21
- Docker and Docker Compose
- NVIDIA NIM API key for live chat calls, supplied as `NVIDIA_API_KEY`

## Build

```bash
./mvnw clean verify
```

On Windows PowerShell:

```powershell
.\mvnw.cmd clean verify
```

PostgreSQL integration tests use Testcontainers and are skipped automatically when Docker is unavailable.

## Run Locally

Package the applications first:

```powershell
.\mvnw.cmd clean package
```

Then start the environment:

```powershell
docker compose up --build
```

Useful endpoints:

- AutoTriage API: `http://localhost:8080`
- Order service: `http://localhost:8081`
- Payment service: `http://localhost:8082`
- Inventory service: `http://localhost:8083`
- Prometheus: `http://localhost:9090`
- Grafana: `http://localhost:3000`
- Elasticsearch: `http://localhost:9200`
- Tempo: `http://localhost:3200`

Grafana defaults are `admin` / `admin`.

## AutoTriage API

Create an incident:

```bash
curl -X POST http://localhost:8080/api/v1/incidents -H "Content-Type: application/json" -d '{"title":"Checkout latency is high","serviceName":"order-service","severity":"HIGH"}'
```

List incidents:

```bash
curl http://localhost:8080/api/v1/incidents
```

Development chat endpoint:

```bash
curl -X POST http://localhost:8080/api/v1/chat -H "Content-Type: application/json" -d '{"message":"What can cause high API latency?"}'
```

Live chat requires `NVIDIA_API_KEY`. The NVIDIA NIM OpenAI-compatible base URL is configured with the required `/v1` prefix.

## Simulator

Generate normal traffic:

```powershell
.\scripts\generate-traffic.ps1 -Requests 100
```

Activate payment slowness:

```powershell
.\scripts\set-failure-mode.ps1 -Mode PAYMENT_SLOW
```

Activate deterministic payment errors:

```powershell
.\scripts\set-failure-mode.ps1 -Mode PAYMENT_ERRORS
```

Activate inventory outage:

```powershell
.\scripts\set-failure-mode.ps1 -Mode INVENTORY_DOWN
```

Return to normal:

```powershell
.\scripts\set-failure-mode.ps1 -Mode NORMAL
```

## Repository Layout

```text
autotriage-service/              AutoTriage backend and incident API
simulator/order-service/         simulated caller service
simulator/payment-service/       simulated dependency with PostgreSQL
simulator/inventory-service/     simulated dependency
observability/                   Prometheus, Grafana, Elasticsearch, OTel config
docker/                          shared Dockerfile
scripts/                         traffic and failure-mode scripts
docs/                            project notes
compose.yml                      local infrastructure and applications
```

## Current Phase

Implemented through Phase 5 foundation:

- Spring Boot AutoTriage service with Spring AI chat integration
- Incident lifecycle API with validation and standard errors
- PostgreSQL persistence with Flyway migrations
- Simulator services with reproducible failure injection
- Prometheus, Grafana provisioning, Elasticsearch log ingestion config, Tempo, and OpenTelemetry Collector configuration

Known limitations:

- AutoTriage does not automatically inspect telemetry yet.
- No RAG, embeddings, vector database, Alertmanager webhook, Kafka, Kubernetes, or automatic remediation is implemented.
- Observability dashboards are starter dashboards intended for local investigation.
