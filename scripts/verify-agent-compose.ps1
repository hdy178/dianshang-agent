$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$composePath = Join-Path $repo 'document/docker/docker-compose-agent.yml'
$dashboardPath = Join-Path $repo 'document/docker/grafana/dashboards/mall-agent.json'
$dockerfilePath = Join-Path $repo 'document/docker/Dockerfile.agent'

foreach ($path in @($composePath, $dashboardPath, $dockerfilePath)) {
    if (-not (Test-Path -LiteralPath $path)) { throw "Missing deployment file: $path" }
}

$compose = Get-Content -Raw -LiteralPath $composePath
foreach ($service in @('mysql:', 'redis:', 'prometheus:', 'grafana:', 'mall-portal:')) {
    if (-not $compose.Contains($service)) { throw "Missing service $service" }
}
foreach ($secret in @('DASHSCOPE_API_KEY:?required', 'MYSQL_ROOT_PASSWORD:?required',
        'MYSQL_PASSWORD:?required', 'REDIS_PASSWORD:?required', 'GRAFANA_ADMIN_PASSWORD:?required')) {
    if (-not $compose.Contains($secret)) { throw "Missing required secret interpolation $secret" }
}
if ($compose -match 'sk-[A-Za-z0-9_-]{20,}') { throw 'Hardcoded API key detected' }
foreach ($service in @('mysql', 'redis')) {
    $pattern = "(?ms)^  $service`:\s*\r?\n(?<body>.*?)(?=^  [a-zA-Z0-9-]+:\s*\r?$|^volumes:|^networks:)"
    $match = [regex]::Match($compose, $pattern)
    if (-not $match.Success) { throw "Unable to inspect service $service" }
    if ($match.Groups['body'].Value -match '(?m)^    ports:') {
        throw 'MySQL and Redis must not publish host ports'
    }
}

$dockerfile = Get-Content -Raw -LiteralPath $dockerfilePath
if ($dockerfile -notmatch '(?m)^USER\s+10001\s*$') { throw 'Application image must run as UID 10001' }

$dashboard = Get-Content -Raw -LiteralPath $dashboardPath | ConvertFrom-Json
if ($dashboard.panels.Count -lt 8) { throw 'Dashboard must contain at least eight operational panels' }
$queries = ($dashboard.panels.targets.expr -join "`n")
foreach ($metric in @('agent_requests_total', 'agent_first_token_latency_seconds',
        'agent_total_latency_seconds', 'agent_tool_calls_total', 'agent_model_tokens_total',
        'agent_degraded_total', 'agent_circuit_open_total', 'agent_confirmation_result_total')) {
    if (-not $queries.Contains($metric)) { throw "Dashboard missing metric $metric" }
}

$docker = Get-Command docker -ErrorAction SilentlyContinue
if ($docker) {
    & $docker.Source compose -f $composePath config --no-interpolate | Out-Null
    if ($LASTEXITCODE -ne 0) { throw 'docker compose config failed' }
}

Write-Output 'Agent deployment configuration verified.'
