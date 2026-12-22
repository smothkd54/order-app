param(
    [int]$LockSeconds = 8,
    [string]$OutDir = "logs"
)

# Lab 10: prove graceful shutdown against the running docker compose stack.
#
# 1. Hold ACCESS EXCLUSIVE on orders for $LockSeconds seconds (stands in for a
#    slow query such as pg_sleep(5)).
# 2. Send GET /api/v1/orders with an admin JWT and wait until PostgreSQL shows
#    that SELECT waiting on the lock, so the request is genuinely in flight.
# 3. Send SIGTERM to the order-app container.
# 4. The request must still return 200 and the container must exit only after
#    Ktor drained it and HikariCP closed its pool (exit code 143, never 137).

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root
New-Item -ItemType Directory -Force -Path $OutDir | Out-Null

function Start-Captured([string]$file, [string]$arguments) {
    $psi = New-Object System.Diagnostics.ProcessStartInfo
    $psi.FileName = $file
    $psi.Arguments = $arguments
    $psi.UseShellExecute = $false
    $psi.RedirectStandardOutput = $true
    $psi.RedirectStandardError = $true
    $psi.CreateNoWindow = $true
    return [System.Diagnostics.Process]::Start($psi)
}

function Invoke-Psql([string]$sql) {
    $out = & docker compose exec -T postgres psql -U gigaide -d corporate_dev -tAc $sql 2>&1
    if ($LASTEXITCODE -ne 0) { throw "psql failed: $out" }
    return (($out | Out-String).Trim())
}

function Wait-ForCount([string]$sql, [int]$minimum, [int]$timeoutMs) {
    $deadline = (Get-Date).AddMilliseconds($timeoutMs)
    while ((Get-Date) -lt $deadline) {
        $count = 0
        [void][int]::TryParse((Invoke-Psql $sql), [ref]$count)
        if ($count -ge $minimum) { return $count }
        Start-Sleep -Milliseconds 100
    }
    return 0
}

$appId = ((docker compose ps -q order-app) | Out-String).Trim()
if (-not $appId) { throw "order-app container is not running. Start it with: docker compose up -d" }

$healthy = $false
for ($i = 0; $i -lt 30; $i++) {
    try {
        $body = (Invoke-WebRequest -Uri "http://localhost:8080/health" -UseBasicParsing -TimeoutSec 2).Content
        if ($body -match '"UP"') { $healthy = $true; break }
    } catch { }
    Start-Sleep -Milliseconds 500
}
if (-not $healthy) { throw "order-app is not healthy; start the stack with: docker compose up -d" }

$login = Invoke-RestMethod -Uri "http://localhost:8080/api/v1/auth/login" -Method Post `
    -ContentType "application/json" -Body '{"username":"admin","password":"admin123"}'
$token = $login.token

$responseFile = Join-Path $OutDir "lab10-graceful-response.json"
$headersFile = Join-Path $OutDir "lab10-graceful-headers.txt"
Remove-Item $responseFile, $headersFile -ErrorAction SilentlyContinue

Write-Host "[1/5] Acquiring ACCESS EXCLUSIVE lock on orders for $LockSeconds s ..."
$lockArgs = "compose exec -T postgres psql -U gigaide -d corporate_dev -v ON_ERROR_STOP=1 -tAc `"BEGIN; LOCK TABLE orders IN ACCESS EXCLUSIVE MODE; SELECT pg_sleep($LockSeconds); COMMIT;`""
$lockProcess = Start-Captured "docker" $lockArgs
$lockStart = Get-Date

$heldSql = "SELECT count(*) FROM pg_locks l JOIN pg_class c ON c.oid = l.relation WHERE c.relname = 'orders' AND l.mode = 'AccessExclusiveLock' AND l.granted"
if ((Wait-ForCount $heldSql 1 5000) -lt 1) { throw "the ACCESS EXCLUSIVE lock was not acquired" }

$requestId = "lab10-graceful-drain-" + (Get-Date -Format "yyyyMMdd-HHmmss")
Write-Host "[2/5] Sending GET /api/v1/orders (admin JWT) ..."
$curlArgs = '-sS --max-time 30 -o "' + $responseFile + '" -D "' + $headersFile +
    '" -w "%{http_code} %{time_total}" -H "Authorization: Bearer ' + $token +
    '" -H "X-Request-ID: ' + $requestId + '" http://localhost:8080/api/v1/orders'
$curlProcess = Start-Captured "curl.exe" $curlArgs
$curlStart = Get-Date

$waitingSql = "SELECT count(*) FROM pg_locks l JOIN pg_class c ON c.oid = l.relation WHERE c.relname = 'orders' AND NOT l.granted"
if ((Wait-ForCount $waitingSql 1 5000) -lt 1) { throw "the order query never reached PostgreSQL" }
$inFlightAt = Get-Date

Write-Host "[3/5] Request is blocked on the table lock; sending SIGTERM to order-app ..."
$killAt = Get-Date
$killOutput = & docker kill --signal=SIGTERM $appId 2>&1
if ($LASTEXITCODE -ne 0) { throw "docker kill failed: $killOutput" }

Write-Host "[4/5] Waiting for the in-flight request to finish ..."
if (-not $curlProcess.WaitForExit(35000)) {
    $curlProcess.Kill()
    throw "curl did not finish within 35 s"
}
$curlDoneAt = Get-Date
$httpResult = $curlProcess.StandardOutput.ReadToEnd().Trim()
$curlErrors = $curlProcess.StandardError.ReadToEnd().Trim()

$deadline = (Get-Date).AddSeconds(35)
$state = "running"
while ((Get-Date) -lt $deadline) {
    $state = ((docker inspect --format "{{.State.Status}}" $appId) | Out-String).Trim()
    if ($state -ne "running") { break }
    Start-Sleep -Milliseconds 200
}
if ($state -eq "running") { throw "order-app did not stop within 35 s of SIGTERM" }
$containerStoppedAt = Get-Date
$exitCode = ((docker inspect --format "{{.State.ExitCode}}" $appId) | Out-String).Trim()
$finishedAt = ((docker inspect --format "{{.State.FinishedAt}}" $appId) | Out-String).Trim()
$oomKilled = ((docker inspect --format "{{.State.OOMKilled}}" $appId) | Out-String).Trim()
$errorMessage = ((docker inspect --format "{{.State.Error}}" $appId) | Out-String).Trim()

$lockProcess.WaitForExit(5000) | Out-Null
$lockOutput = ($lockProcess.StandardOutput.ReadToEnd() + $lockProcess.StandardError.ReadToEnd()).Trim()

Write-Host "[5/5] Collecting container logs and writing evidence ..."
Start-Sleep -Milliseconds 500
$logLines = @(& docker logs $appId 2>&1 | ForEach-Object { "$_" })
$logLines | Set-Content -Encoding utf8 (Join-Path $OutDir "lab10-graceful-app.jsonl")
$lockOutput | Set-Content -Encoding utf8 (Join-Path $OutDir "lab10-graceful-lock.txt")

# Container logs can contain earlier runs; only events from this run's SIGTERM
# onward are relevant to this shutdown.
$windowStart = $killAt.ToUniversalTime().AddSeconds(-2)
$events = @()
foreach ($line in $logLines) {
    $trimmed = $line.Trim()
    if (-not $trimmed.StartsWith("{")) { continue }
    try {
        $event = $trimmed | ConvertFrom-Json
        $stamp = [DateTimeOffset]::Parse($event.timestamp)
        if ($stamp -ge $windowStart) { $events += $event }
    } catch { }
}
$signalLog = $events | Where-Object { $_.message -like "Shutdown signal received*" } | Select-Object -Last 1
$requestLog = $events | Where-Object {
    $_.logger -eq "com.example.api.RequestLog" -and
    $_.requestId -eq $requestId -and
    $_.message -like "GET /api/v1/orders*"
} | Select-Object -First 1
$poolLogs = @($events | Where-Object { $_.logger -like "com.zaxxer.hikari*" -and $_.message -like "corporate-pool - Shutdown*" })
$doneLog = $events | Where-Object { $_.message -like "Shutdown complete*" } | Select-Object -Last 1

$parts = $httpResult -split " "
$httpCode = $parts[0]
$httpTime = if ($parts.Length -gt 1) { $parts[1] } else { "?" }
$responseBody = if (Test-Path $responseFile) { (Get-Content $responseFile -Raw).Trim() } else { "" }
$headers = if (Test-Path $headersFile) { Get-Content $headersFile } else { @() }
$requestIdHeader = ($headers | Where-Object { $_ -match "^X-Request-ID:" } | Select-Object -First 1)

$lines = New-Object System.Collections.Generic.List[string]
$lines.Add("Lab 10 - graceful shutdown evidence ($(Get-Date -Format o))")
$lines.Add("")
$lines.Add("Container: order-app id=$appId (docker compose stack)")
$lines.Add("SIGTERM: sent while GET /api/v1/orders was blocked inside PostgreSQL")
$lines.Add("  lock held: BEGIN; LOCK TABLE orders IN ACCESS EXCLUSIVE MODE; SELECT pg_sleep($LockSeconds); COMMIT;")
$lines.Add("")
$lines.Add(("Timeline (ms from lock start):"))
$lines.Add(("  {0,6} ms  lock process started" -f 0))
$lines.Add(("  {0,6} ms  GET /api/v1/orders started (admin JWT, X-Request-ID: $requestId)" -f [int]($curlStart - $lockStart).TotalMilliseconds))
$lines.Add(("  {0,6} ms  PostgreSQL confirms the SELECT is waiting on the lock (request in flight)" -f [int]($inFlightAt - $lockStart).TotalMilliseconds))
$lines.Add(("  {0,6} ms  SIGTERM sent to order-app" -f [int]($killAt - $lockStart).TotalMilliseconds))
$lines.Add(("  {0,6} ms  HTTP response received by curl" -f [int]($curlDoneAt - $lockStart).TotalMilliseconds))
$lines.Add(("  {0,6} ms  order-app container stopped (docker state: {1})" -f [int]($containerStoppedAt - $lockStart).TotalMilliseconds, $state))
$lines.Add("")
$lines.Add("HTTP result: status=$httpCode time=${httpTime}s")
$lines.Add("Response X-Request-ID header: $requestIdHeader")
$lines.Add("Response body: $responseBody")
if ($curlErrors) { $lines.Add("curl stderr: $curlErrors") }
$lines.Add("")
$lines.Add("Container exit: ExitCode=$exitCode OOMKilled=$oomKilled Error='$errorMessage' FinishedAt=$finishedAt")
$lines.Add("(143 = 128 + SIGTERM: the JVM ran its shutdown hook and exited normally; 137 would mean SIGKILL)")
$lines.Add("")
$lines.Add("Lock SQL output:")
foreach ($l in ($lockOutput -split "`r?`n")) { if ($l.Trim() -ne "") { $lines.Add("  $l") } }
$lines.Add("")
$lines.Add("Structured JSON log evidence:")
if ($signalLog) { $lines.Add("  $($signalLog.timestamp) $($signalLog.message)") } else { $lines.Add("  MISSING: shutdown signal log") }
if ($requestLog) {
    $lines.Add("  $($requestLog.timestamp) $($requestLog.message) [logger=$($requestLog.logger) requestId=$($requestLog.requestId) userId=$($requestLog.userId)]")
} else {
    $lines.Add("  MISSING: request log for $requestId")
}
foreach ($p in $poolLogs) { $lines.Add("  $($p.timestamp) $($p.message) [logger=$($p.logger)]") }
if ($doneLog) { $lines.Add("  $($doneLog.timestamp) $($doneLog.message)") } else { $lines.Add("  MISSING: shutdown complete log") }
$lines.Add("")
$lines.Add("Full JSONL container log: logs/lab10-graceful-app.jsonl")

$checks = @(
    ($httpCode -eq "200"),
    (($responseBody -eq "[]") -or ($responseBody -match '"id"')),
    ($requestIdHeader -eq "X-Request-ID: $requestId"),
    ($null -ne $requestLog),
    ($requestLog.userId -eq "a0000000-0000-4000-8000-000000000001"),
    ($requestLog.message -like "*-> 200*"),
    ($null -ne $signalLog),
    ($poolLogs.Count -ge 2),
    ($null -ne $doneLog),
    ($exitCode -eq "143"),
    ($curlDoneAt -lt [DateTime]::Parse($finishedAt).ToLocalTime())
)
$ok = ($checks -notcontains $false) -and ($checks -notcontains $null)
$lines.Add("")
$lines.Add("VERDICT: " + $(if ($ok) { "PASS - the in-flight request completed with 200, then the pool closed and the JVM exited on SIGTERM." } else { "CHECK FAILED - inspect the values above." }))

$summaryPath = Join-Path $OutDir "lab10-graceful-shutdown.txt"
$lines | Set-Content -Encoding utf8 $summaryPath
$lines | ForEach-Object { Write-Host $_ }

if ($ok) { exit 0 } else { exit 1 }
