param(
    [ValidateSet("NORMAL", "DB_POOL_EXHAUSTION", "BAD_DEPLOY_REGRESSION", "DOWNSTREAM_TIMEOUT", "AUTH_CONFIG_ROTATION_FAULT", "PAYMENT_SLOW", "PAYMENT_ERRORS")]
    [string]$Scenario = "NORMAL",
    [string]$PaymentUrl = "http://localhost:8082"
)

Write-Host "Triggering chaos scenario: $Scenario on $PaymentUrl" -ForegroundColor Yellow

try {
    $res = Invoke-RestMethod -Method Post -Uri "$PaymentUrl/internal/chaos/$Scenario"
    Write-Host "Chaos state successfully updated:" -ForegroundColor Green
    $res | Format-List
}
catch {
    Write-Error "Failed to update chaos state: $($_.Exception.Message)"
}
