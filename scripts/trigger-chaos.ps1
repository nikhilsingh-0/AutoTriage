param(
    [ValidateSet("DB_POOL_EXHAUSTION", "BAD_DEPLOY_REGRESSION", "DOWNSTREAM_TIMEOUT", "AUTH_CONFIG_ROTATION_FAULT", "NORMAL")]
    [string]$Scenario = "DB_POOL_EXHAUSTION",
    [string]$AutoTriageUrl = "http://localhost:8080",
    [string]$PaymentUrl = "http://localhost:8082",
    [int]$PollTimeoutSeconds = 45
)

$ErrorActionPreference = "Stop"

Write-Host "`n============================================================" -ForegroundColor Cyan
Write-Host "     AutoTriage End-to-End Chaos Automation Harness         " -ForegroundColor Cyan
Write-Host "============================================================`n" -ForegroundColor Cyan

# 1. Inject Chaos Scenario into payment-service
Write-Host "[1/4] Injecting chaos scenario '$Scenario' into payment-service ($PaymentUrl)..." -ForegroundColor Yellow
try {
    $chaosRes = Invoke-RestMethod -Method Post -Uri "$PaymentUrl/internal/chaos/$Scenario"
    Write-Host "      Chaos activated: $($chaosRes | ConvertTo-Json -Compress)" -ForegroundColor Green
} catch {
    Write-Warning "      Could not reach payment-service chaos endpoint: $($_.Exception.Message)"
    Write-Host "      (Proceeding with alert simulation against AutoTriage directly)`n" -ForegroundColor DarkGray
}

if ($Scenario -eq "NORMAL") {
    Write-Host "`nChaos reset to NORMAL complete.`n" -ForegroundColor Green
    exit 0
}

# 2. Fire simulated Alertmanager webhook to AutoTriage
Write-Host "`n[2/4] Firing Alertmanager webhook to AutoTriage ($AutoTriageUrl/api/v1/alerts)..." -ForegroundColor Yellow

$fingerprint = switch ($Scenario) {
    "DB_POOL_EXHAUSTION"          { "fp-chaos-pool-" + [Guid]::NewGuid().ToString().Substring(0, 8) }
    "BAD_DEPLOY_REGRESSION"       { "fp-chaos-deploy-" + [Guid]::NewGuid().ToString().Substring(0, 8) }
    "DOWNSTREAM_TIMEOUT"          { "fp-chaos-timeout-" + [Guid]::NewGuid().ToString().Substring(0, 8) }
    "AUTH_CONFIG_ROTATION_FAULT"  { "fp-chaos-auth-" + [Guid]::NewGuid().ToString().Substring(0, 8) }
}

$alertName = switch ($Scenario) {
    "DB_POOL_EXHAUSTION"          { "HikariPoolExhausted" }
    "BAD_DEPLOY_REGRESSION"       { "PaymentErrorRateSpike" }
    "DOWNSTREAM_TIMEOUT"          { "PaymentLatencyDegraded" }
    "AUTH_CONFIG_ROTATION_FAULT"  { "PaymentUnauthorizedSpike" }
}

$severity = switch ($Scenario) {
    "DB_POOL_EXHAUSTION"          { "critical" }
    "AUTH_CONFIG_ROTATION_FAULT"  { "critical" }
    default                       { "high" }
}

$webhookPayload = @{
    receiver = "autotriage-webhook"
    status   = "firing"
    alerts   = @(
        @{
            status       = "firing"
            fingerprint  = $fingerprint
            labels       = @{
                alertname = $alertName
                service   = "payment-service"
                severity  = $severity
                namespace = "default"
            }
            annotations  = @{
                summary     = "Autonomous chaos test: $alertName"
                description = "Automated failure injection triggered scenario $Scenario"
            }
            startsAt     = (Get-Date).ToUniversalTime().ToString("yyyy-MM-ddTHH:mm:ssZ")
        }
    )
} | ConvertTo-Json -Depth 5

try {
    $alertRes = Invoke-RestMethod -Method Post -Uri "$AutoTriageUrl/api/v1/alerts" -ContentType "application/json" -Body $webhookPayload
    $incidentId = $alertRes.incidentId
    Write-Host "      Alert ingested successfully! Incident ID: $incidentId" -ForegroundColor Green
} catch {
    Write-Error "Failed to dispatch alert webhook to AutoTriage: $($_.Exception.Message)"
    exit 1
}

# 3. Poll for Investigation Completion
Write-Host "`n[3/4] Polling AutoTriage for diagnosis (Timeout: ${PollTimeoutSeconds}s)..." -ForegroundColor Yellow

$stopwatch = [System.Diagnostics.Stopwatch]::StartNew()
$diagnosed = $false
$diagnosis = $null

while ($stopwatch.Elapsed.TotalSeconds -lt $PollTimeoutSeconds) {
    Start-Sleep -Seconds 2
    try {
        $incident = Invoke-RestMethod -Method Get -Uri "$AutoTriageUrl/api/v1/incidents?service=payment-service"
        $target = $incident | Where-Object { $_.id -eq $incidentId }
        if ($target -and $target.status -eq "DIAGNOSED") {
            $diagnosed = $true
            break
        }
        Write-Host "      Status: $($target.status) (Elapsed: $([int]$stopwatch.Elapsed.TotalSeconds)s)..." -ForegroundColor DarkGray
    } catch {
        # Retry until available
    }
}

if (-not $diagnosed) {
    Write-Warning "Timed out waiting for incident $incidentId to reach DIAGNOSED."
} else {
    Write-Host "      Investigation completed in $([int]$stopwatch.Elapsed.TotalSeconds)s!" -ForegroundColor Green
}

# 4. Fetch Diagnosis and Audit Timeline
Write-Host "`n[4/4] Retrieving Incident Diagnosis & Timeline..." -ForegroundColor Yellow

try {
    $diagnosis = Invoke-RestMethod -Method Get -Uri "$AutoTriageUrl/api/v1/incidents/$incidentId/diagnosis"
    Write-Host "`n============================================================" -ForegroundColor Cyan
    Write-Host "                    DIAGNOSIS REPORT                        " -ForegroundColor Cyan
    Write-Host "============================================================" -ForegroundColor Cyan
    Write-Host "Incident ID: $($diagnosis.incidentId)" -ForegroundColor White
    Write-Host "Root Cause:  $($diagnosis.probableRootCause)" -ForegroundColor Yellow
    Write-Host "Confidence:  $($diagnosis.confidence)" -ForegroundColor Green
    Write-Host "Reasoning:   $($diagnosis.confidenceReasoning)" -ForegroundColor DarkGray

    Write-Host "`nHypotheses:" -ForegroundColor Cyan
    foreach ($h in $diagnosis.hypotheses) {
        $icon = if ($h.status -eq "SUPPORTED") { "[✓]" } else { "[✗]" }
        $color = if ($h.status -eq "SUPPORTED") { "Green" } else { "DarkGray" }
        Write-Host "  $icon $($h.name): $($h.status) - $($h.reason)" -ForegroundColor $color
    }

    Write-Host "`nRecommended Actions:" -ForegroundColor Cyan
    foreach ($act in $diagnosis.recommendedActions) {
        Write-Host "  • $act" -ForegroundColor White
    }
} catch {
    Write-Warning "Could not fetch diagnosis for incident $incidentId: $($_.Exception.Message)"
}

try {
    $timeline = Invoke-RestMethod -Method Get -Uri "$AutoTriageUrl/api/v1/incidents/$incidentId/timeline"
    Write-Host "`n============================================================" -ForegroundColor Cyan
    Write-Host "                   INVESTIGATION TIMELINE                   " -ForegroundColor Cyan
    Write-Host "============================================================" -ForegroundColor Cyan
    Write-Host "Total Steps:  $($timeline.totalSteps)" -ForegroundColor White
    Write-Host "Total Events: $($timeline.totalEvents)" -ForegroundColor White

    foreach ($entry in $timeline.timeline) {
        $typeTag = if ($entry.entryType -eq "TOOL_STEP") { "[STEP $($entry.stepNumber)]" } else { "[EVENT] " }
        Write-Host "  $typeTag $($entry.timestamp) - $($entry.title)" -ForegroundColor DarkYellow
    }
} catch {
    Write-Warning "Could not fetch timeline for incident $incidentId: $($_.Exception.Message)"
}

Write-Host "`n============================================================" -ForegroundColor Green
Write-Host "               Chaos Verification Complete                  " -ForegroundColor Green
Write-Host "============================================================`n" -ForegroundColor Green
