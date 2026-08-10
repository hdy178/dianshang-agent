$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$pidFile = Join-Path $repo '.runtime\enterprise-mall\processes.json'

function Test-WorkspaceProcess([int]$Port, $Process) {
    if (-not $Process -or -not $Process.CommandLine) { return $false }
    if ($Process.CommandLine.Contains($repo)) { return $true }
    return $Port -eq 8085 -and $Process.Name -eq 'java.exe' -and
        $Process.CommandLine -match '(?i)mall-portal[\\/]target[\\/]mall-portal-[^ ]+\.jar'
}

if (Test-Path -LiteralPath $pidFile) {
    $processes = Get-Content -Raw -LiteralPath $pidFile | ConvertFrom-Json
    foreach ($processId in @($processes.backend, $processes.storefront, $processes.agent)) {
        if (-not $processId) { continue }
        $process = Get-CimInstance Win32_Process -Filter "ProcessId=$processId" -ErrorAction SilentlyContinue
        if (Test-WorkspaceProcess 0 $process) {
            Stop-Process -Id $processId -Force -ErrorAction SilentlyContinue
        }
    }
    Remove-Item -LiteralPath $pidFile -Force
}

foreach ($port in @(8085, 4173, 4174)) {
    Get-NetTCPConnection -State Listen -LocalPort $port -ErrorAction SilentlyContinue | ForEach-Object {
        $process = Get-CimInstance Win32_Process -Filter "ProcessId=$($_.OwningProcess)" -ErrorAction SilentlyContinue
        if (Test-WorkspaceProcess $port $process) {
            Stop-Process -Id $_.OwningProcess -Force -ErrorAction SilentlyContinue
        }
    }
}

Write-Output 'Mall Enterprise application processes stopped.'
