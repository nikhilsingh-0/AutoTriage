param(
    [int]$Requests = 100,
    [int]$DelayMs = 150,
    [string]$BaseUrl = "http://localhost:8081",
    [switch]$Continuous
)

Write-Host "AutoTriage Traffic Generator targeting $BaseUrl/orders (Continuous: $Continuous)" -ForegroundColor Cyan

$count = 0
while ($Continuous -or ($count -lt $Requests)) {
    $count++
    $body = @{
        productId = "PROD-$((Get-Random -Minimum 1 -Maximum 50))"
        quantity = (Get-Random -Minimum 1 -Maximum 3)
        amount = [math]::Round((Get-Random -Minimum 10.0 -Maximum 100.0), 2)
    } | ConvertTo-Json

    try {
        $res = Invoke-RestMethod -Method Post -Uri "$BaseUrl/orders" -ContentType "application/json" -Body $body -TimeoutSec 7
        Write-Host "[$count] Order created: $($res.id) payment: $($res.paymentId)" -ForegroundColor Green
    }
    catch {
        Write-Host "[$count] Order failed: $($_.Exception.Message)" -ForegroundColor Red
    }

    Start-Sleep -Milliseconds $DelayMs
}
