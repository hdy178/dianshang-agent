[CmdletBinding()]
param(
    [string]$MySqlBin
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$initializeScript = Join-Path $PSScriptRoot 'Initialize-EnterpriseMall.ps1'
$startScript = Join-Path $PSScriptRoot 'Start-EnterpriseMySql.ps1'
$credentialsFile = Join-Path $env:LOCALAPPDATA 'MallEnterprise\mysql-enterprise\credentials.psd1'

function Invoke-MySqlScalar {
    param(
        [string]$Client,
        [string]$Username,
        [string]$Password,
        [string]$Sql
    )

    $previousPassword = $env:MYSQL_PWD
    try {
        $env:MYSQL_PWD = $Password
        $value = & $Client --protocol=TCP --host=127.0.0.1 --port=3307 --user=$Username --connect-timeout=5 --database=mall_enterprise --batch --skip-column-names --silent --execute=$Sql
        if ($LASTEXITCODE -ne 0) {
            throw 'MySQL verification query failed.'
        }
        return ($value | Select-Object -First 1)
    } finally {
        if ($null -eq $previousPassword) {
            Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
        } else {
            $env:MYSQL_PWD = $previousPassword
        }
    }
}

function Stop-LocalMySql {
    param([string]$AdminClient, [string]$RootPassword)

    $previousPassword = $env:MYSQL_PWD
    try {
        $env:MYSQL_PWD = $RootPassword
        & $AdminClient --protocol=TCP --host=127.0.0.1 --port=3307 --user=root --connect-timeout=5 shutdown
        if ($LASTEXITCODE -ne 0) {
            throw 'Workspace-local MySQL shutdown failed.'
        }
    } finally {
        if ($null -eq $previousPassword) {
            Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
        } else {
            $env:MYSQL_PWD = $previousPassword
        }
    }
}

function Test-MySqlPort {
    $client = New-Object System.Net.Sockets.TcpClient
    try {
        $async = $client.BeginConnect('127.0.0.1', 3307, $null, $null)
        if (-not $async.AsyncWaitHandle.WaitOne(500)) {
            return $false
        }
        $client.EndConnect($async)
        return $true
    } catch {
        return $false
    } finally {
        $client.Dispose()
    }
}

function Wait-ForMySqlStop {
    $deadline = (Get-Date).AddSeconds(10)
    while ((Get-Date) -lt $deadline) {
        if (-not (Test-MySqlPort)) {
            return
        }
        Start-Sleep -Milliseconds 250
    }
    throw 'Workspace-local MySQL did not stop within 10 seconds.'
}

$arguments = @{ ForceLocal = $true }
if (-not [string]::IsNullOrWhiteSpace($MySqlBin)) {
    $arguments.MySqlBin = $MySqlBin
}
$bootstrap = & $initializeScript @arguments
$credentials = Import-PowerShellDataFile -LiteralPath $credentialsFile
$binDirectory = if ([string]::IsNullOrWhiteSpace($MySqlBin)) { 'C:\Program Files\MySQL\MySQL Server 8.0\bin' } else { $MySqlBin }
$client = Join-Path $binDirectory 'mysql.exe'
$adminClient = Join-Path $binDirectory 'mysqladmin.exe'
if (-not (Test-Path -LiteralPath $client) -or -not (Test-Path -LiteralPath $adminClient)) {
    throw 'MySQL 8 client binaries were not found.'
}

$schemaCharset = Invoke-MySqlScalar -Client $client -Username $credentials.ApplicationUsername -Password $credentials.ApplicationPassword -Sql "SELECT default_character_set_name FROM information_schema.schemata WHERE schema_name='mall_enterprise';"
if ($schemaCharset -ne 'utf8mb4') {
    throw 'mall_enterprise is not configured for utf8mb4.'
}

$coreTableCount = [int](Invoke-MySqlScalar -Client $client -Username $credentials.ApplicationUsername -Password $credentials.ApplicationPassword -Sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='mall_enterprise' AND table_name IN ('pms_product', 'oms_order', 'ums_member');")
if ($coreTableCount -ne 3) {
    throw 'One or more required core tables are missing.'
}

$beforeCount = Invoke-MySqlScalar -Client $client -Username $credentials.ApplicationUsername -Password $credentials.ApplicationPassword -Sql 'SELECT COUNT(*) FROM pms_product;'
Stop-LocalMySql -AdminClient $adminClient -RootPassword $credentials.RootPassword
Wait-ForMySqlStop
$startArguments = @{}
if (-not [string]::IsNullOrWhiteSpace($MySqlBin)) {
    $startArguments.MySqlBin = $MySqlBin
}
$null = & $startScript @startArguments
$afterCount = Invoke-MySqlScalar -Client $client -Username $credentials.ApplicationUsername -Password $credentials.ApplicationPassword -Sql 'SELECT COUNT(*) FROM pms_product;'
if ($beforeCount -ne $afterCount) {
    throw 'Row counts did not survive the MySQL restart.'
}

Write-Output 'PASS: mall_enterprise schema, core tables, utf8mb4, and restart persistence verified.'
