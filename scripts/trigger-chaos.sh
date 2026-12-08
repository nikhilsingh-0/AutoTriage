#!/usr/bin/env bash
# ==============================================================================
# AutoTriage End-to-End Chaos Automation Harness (Phase 8 Section 14)
# ==============================================================================

set -euo pipefail

SCENARIO="${1:-DB_POOL_EXHAUSTION}"
AUTOTRIAGE_URL="${AUTOTRIAGE_URL:-http://localhost:8080}"
PAYMENT_URL="${PAYMENT_URL:-http://localhost:8082}"
POLL_TIMEOUT="${POLL_TIMEOUT:-45}"

echo ""
echo "============================================================"
echo "     AutoTriage End-to-End Chaos Automation Harness         "
echo "============================================================"
echo ""

# 1. Inject Chaos into payment-service
echo "[1/4] Injecting chaos scenario '$SCENARIO' into payment-service ($PAYMENT_URL)..."
if curl -s -f -X POST "$PAYMENT_URL/internal/chaos/$SCENARIO" > /dev/null 2>&1; then
    echo "      Chaos state successfully updated to $SCENARIO"
else
    echo "      (payment-service not responding; proceeding with alert simulation)"
fi

if [ "$SCENARIO" = "NORMAL" ]; then
    echo "Reset to NORMAL complete."
    exit 0
fi

# 2. Fire simulated Alertmanager webhook to AutoTriage
echo ""
echo "[2/4] Firing Alertmanager webhook to AutoTriage ($AUTOTRIAGE_URL/api/v1/alerts)..."

RAND_SUFFIX=$(head /dev/urandom | tr -dc A-Za-z0-9 | head -c 8 || echo "12345678")
FINGERPRINT="fp-chaos-${SCENARIO,,}-${RAND_SUFFIX}"

case "$SCENARIO" in
    DB_POOL_EXHAUSTION)
        ALERT_NAME="HikariPoolExhausted"
        SEVERITY="critical"
        ;;
    BAD_DEPLOY_REGRESSION)
        ALERT_NAME="PaymentErrorRateSpike"
        SEVERITY="high"
        ;;
    DOWNSTREAM_TIMEOUT)
        ALERT_NAME="PaymentLatencyDegraded"
        SEVERITY="high"
        ;;
    AUTH_CONFIG_ROTATION_FAULT)
        ALERT_NAME="PaymentUnauthorizedSpike"
        SEVERITY="critical"
        ;;
    *)
        ALERT_NAME="GeneralServiceDegradation"
        SEVERITY="high"
        ;;
esac

WEBHOOK_PAYLOAD=$(cat <<EOF
{
  "receiver": "autotriage-webhook",
  "status": "firing",
  "alerts": [
    {
      "status": "firing",
      "fingerprint": "$FINGERPRINT",
      "labels": {
        "alertname": "$ALERT_NAME",
        "service": "payment-service",
        "severity": "$SEVERITY",
        "namespace": "default"
      },
      "annotations": {
        "summary": "Autonomous chaos test: $ALERT_NAME",
        "description": "Automated failure injection triggered scenario $SCENARIO"
      },
      "startsAt": "$(date -u +'%Y-%m-%dT%H:%M:%SZ')"
    }
  ]
}
EOF
)

ALERT_RESP=$(curl -s -f -X POST "$AUTOTRIAGE_URL/api/v1/alerts" \
    -H "Content-Type: application/json" \
    -d "$WEBHOOK_PAYLOAD")

INCIDENT_ID=$(echo "$ALERT_RESP" | grep -o '"incidentId":"[^"]*' | cut -d'"' -f4 || echo "")

if [ -z "$INCIDENT_ID" ]; then
    echo "Failed to extract incidentId from alert response: $ALERT_RESP"
    exit 1
fi

echo "      Alert ingested successfully! Incident ID: $INCIDENT_ID"

# 3. Poll for Investigation Completion
echo ""
echo "[3/4] Polling AutoTriage for diagnosis (Timeout: ${POLL_TIMEOUT}s)..."

ELAPSED=0
DIAGNOSED=0

while [ "$ELAPSED" -lt "$POLL_TIMEOUT" ]; do
    sleep 2
    ELAPSED=$((ELAPSED + 2))

    if curl -s -f "$AUTOTRIAGE_URL/api/v1/incidents/$INCIDENT_ID/diagnosis" > /dev/null 2>&1; then
        DIAGNOSED=1
        break
    fi
    echo "      Waiting for diagnosis... (${ELAPSED}s elapsed)"
done

if [ "$DIAGNOSED" -eq 1 ]; then
    echo "      Investigation completed in ${ELAPSED}s!"
else
    echo "      Warning: Timed out waiting for incident to reach DIAGNOSED."
fi

# 4. Fetch Diagnosis and Audit Timeline
echo ""
echo "[4/4] Retrieving Incident Diagnosis & Timeline..."

echo ""
echo "============================================================"
echo "                    DIAGNOSIS REPORT                        "
echo "============================================================"
curl -s "$AUTOTRIAGE_URL/api/v1/incidents/$INCIDENT_ID/diagnosis" || echo "Could not fetch diagnosis"

echo ""
echo "============================================================"
echo "                   INVESTIGATION TIMELINE                   "
echo "============================================================"
curl -s "$AUTOTRIAGE_URL/api/v1/incidents/$INCIDENT_ID/timeline" || echo "Could not fetch timeline"

echo ""
echo "============================================================"
echo "               Chaos Verification Complete                  "
echo "============================================================"
echo ""
