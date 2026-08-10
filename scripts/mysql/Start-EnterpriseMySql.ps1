[CmdletBinding()]
param(
    [string]$MySqlBin
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$runtimeRoot = Join-Path $env:LOCALAPPDATA 'MallEnterprise\mysql-enterprise'
$dataDirectory = Join-Path $runtimeRoot 'data'
$credentialsFile = Join-Path $runtimeRoot 'credentials.psd1'
$contractFile = Join-Path $runtimeRoot 'enterprise-env.ps1'
$jwtSecretFile = Join-Path $runtimeRoot 'portal-jwt-secret'
$configFile = Join-Path $runtimeRoot 'my.ini'
$pidFile = Join-Path $runtimeRoot 'mysql.pid'
$securityMarker = Join-Path $runtimeRoot 'root-password-configured'
$port = 3307
$database = 'mall_enterprise'
$applicationUsername = 'mall_app'
$clientTimeoutSeconds = 30

function Invoke-BoundedProcess {
    param(
        [string]$FilePath,
        [string[]]$Arguments,
        [int]$TimeoutSeconds,
        [string]$Description,
        [string]$StandardInputPath
    )

    $inputStream = $null
    try {
        $startInfo = New-Object System.Diagnostics.ProcessStartInfo
        $startInfo.FileName = $FilePath
        $startInfo.Arguments = $Arguments -join ' '
        $startInfo.UseShellExecute = $false
        $startInfo.CreateNoWindow = $true
        $startInfo.RedirectStandardOutput = $true
        $startInfo.RedirectStandardError = $true
        $startInfo.RedirectStandardInput = -not [string]::IsNullOrWhiteSpace($StandardInputPath)
        $process = New-Object System.Diagnostics.Process
        $process.StartInfo = $startInfo
        if (-not $process.Start()) {
            throw "$Description could not be started."
        }
        $stdoutTask = $process.StandardOutput.ReadToEndAsync()
        $stderrTask = $process.StandardError.ReadToEndAsync()
        if ($startInfo.RedirectStandardInput) {
            $inputStream = [System.IO.File]::OpenRead($StandardInputPath)
            $inputStream.CopyTo($process.StandardInput.BaseStream)
            $process.StandardInput.Close()
        }
        if (-not $process.WaitForExit($TimeoutSeconds * 1000)) {
            Stop-Process -Id $process.Id -Force -ErrorAction SilentlyContinue
            $process.WaitForExit()
            throw "$Description timed out after $TimeoutSeconds seconds."
        }
        $process.WaitForExit()
        $stdout = [string]$stdoutTask.GetAwaiter().GetResult()
        $stderr = [string]$stderrTask.GetAwaiter().GetResult()
        $exitCode = $process.ExitCode
        if ($exitCode -ne 0) {
            $detail = ("$stderr").Trim()
            if ([string]::IsNullOrWhiteSpace($detail)) {
                throw "$Description failed with exit code $exitCode."
            }
            throw "$Description failed: $detail"
        }
        return ("$stdout").TrimEnd()
    } finally {
        if ($null -ne $inputStream) {
            $inputStream.Dispose()
        }
    }
}

function Resolve-MySqlBin {
    param([string]$RequestedBin)

    $candidates = @()
    if (-not [string]::IsNullOrWhiteSpace($RequestedBin)) {
        $candidates += $RequestedBin
    }
    $candidates += 'C:\Program Files\MySQL\MySQL Server 8.0\bin'

    foreach ($candidate in $candidates) {
        $mysql = Join-Path $candidate 'mysql.exe'
        $mysqld = Join-Path $candidate 'mysqld.exe'
        if ((Test-Path -LiteralPath $mysql) -and (Test-Path -LiteralPath $mysqld)) {
            $version = Invoke-BoundedProcess -FilePath $mysqld -Arguments @('--version') -TimeoutSeconds 10 -Description 'MySQL version check'
            if ($version -match 'Ver 8\.') {
                return [pscustomobject]@{ Client = $mysql; Server = $mysqld; Directory = $candidate }
            }
        }
    }

    throw 'MySQL 8 binaries were not found. Set -MySqlBin to the MySQL Server 8.0 bin directory.'
}

function New-LocalSecret {
    $bytes = New-Object byte[] 32
    $rng = [System.Security.Cryptography.RandomNumberGenerator]::Create()
    try {
        $rng.GetBytes($bytes)
    } finally {
        $rng.Dispose()
    }
    return (($bytes | ForEach-Object { $_.ToString('x2') }) -join '')
}

function Write-Utf8File {
    param([string]$Path, [string]$Content)
    $encoding = New-Object System.Text.UTF8Encoding($false)
    [System.IO.File]::WriteAllText($Path, $Content, $encoding)
}

function Read-OrCreate-PortalJwtSecret {
    if (Test-Path -LiteralPath $jwtSecretFile) {
        $secret = [System.IO.File]::ReadAllText($jwtSecretFile).Trim()
    } else {
        $secret = New-LocalSecret
        Write-Utf8File -Path $jwtSecretFile -Content $secret
    }
    if ($secret.Length -lt 64 -or $secret -notmatch '^[a-f0-9]+$') {
        throw 'The local Portal JWT secret file is invalid.'
    }
    return $secret
}

function Write-LocalCredentials {
    $rootPassword = New-LocalSecret
    $applicationPassword = New-LocalSecret
    $content = @"
@{
    Database = '$database'
    ApplicationUsername = '$applicationUsername'
    ApplicationPassword = '$applicationPassword'
    RootUsername = 'root'
    RootPassword = '$rootPassword'
    Port = $port
}
"@
    Write-Utf8File -Path $credentialsFile -Content $content
}

function Read-LocalCredentials {
    if (-not (Test-Path -LiteralPath $credentialsFile)) {
        throw 'Local MySQL data exists but its ignored credential file is missing. Refusing to change the local root account.'
    }

    $credentials = Import-PowerShellDataFile -LiteralPath $credentialsFile
    foreach ($name in 'Database', 'ApplicationUsername', 'ApplicationPassword', 'RootUsername', 'RootPassword', 'Port') {
        if ($null -eq $credentials[$name] -or [string]::IsNullOrWhiteSpace([string]$credentials[$name])) {
            throw "Local MySQL credential file is missing $name."
        }
    }
    return $credentials
}

function ConvertTo-MySqlPath {
    param([string]$Path)
    return $Path.Replace('\', '/')
}

function Write-MySqlConfig {
    param([string]$BinDirectory)

    $logDirectory = Join-Path $runtimeRoot 'logs'
    $baseDirectory = Split-Path -Parent $BinDirectory
    New-Item -ItemType Directory -Force -Path $runtimeRoot, $logDirectory | Out-Null
    $content = @"
[client]
default-character-set=utf8mb4

[mysqld]
basedir="$(ConvertTo-MySqlPath $baseDirectory)"
datadir="$(ConvertTo-MySqlPath $dataDirectory)"
port=$port
bind-address=127.0.0.1
mysqlx=0
character-set-server=utf8mb4
collation-server=utf8mb4_0900_ai_ci
pid-file="$(ConvertTo-MySqlPath (Join-Path $runtimeRoot 'mysql.pid'))"
log-error="$(ConvertTo-MySqlPath (Join-Path $logDirectory 'mysql.err'))"
"@
    Write-Utf8File -Path $configFile -Content $content
}

function Invoke-MySql {
    param(
        [string]$Client,
        [string]$Username,
        [AllowNull()][string]$Password,
        [string]$Sql
    )

    $previousPassword = $env:MYSQL_PWD
    $sqlPath = $null
    try {
        if ($null -eq $Password) {
            Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
        } else {
            $env:MYSQL_PWD = $Password
        }
        $sqlPath = Join-Path ([System.IO.Path]::GetTempPath()) ("enterprise-mysql-$([guid]::NewGuid().ToString('N')).sql")
        Write-Utf8File -Path $sqlPath -Content $Sql
        $output = Invoke-BoundedProcess -FilePath $Client -Arguments @(
            '--protocol=TCP', '--host=127.0.0.1', "--port=$port", "--user=$Username",
            '--connect-timeout=5', '--batch', '--skip-column-names', '--silent'
        ) -TimeoutSeconds $clientTimeoutSeconds -Description 'MySQL command' -StandardInputPath $sqlPath
        if ([string]::IsNullOrWhiteSpace($output)) {
            return @()
        }
        return @($output -split "`r?`n")
    } finally {
        if ($null -ne $sqlPath) {
            Remove-Item -LiteralPath $sqlPath -Force -ErrorAction SilentlyContinue
        }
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
        $async = $client.BeginConnect('127.0.0.1', $port, $null, $null)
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

function Wait-ForMySql {
    param([System.Diagnostics.Process]$Process)

    $deadline = (Get-Date).AddSeconds(45)
    while ((Get-Date) -lt $deadline) {
        if (Test-MySqlPort) {
            return
        }
        if ($null -ne $Process -and $Process.HasExited) {
            break
        }
        Start-Sleep -Seconds 1
    }
    throw 'Workspace-local MySQL 8 did not start on 127.0.0.1:3307.'
}

function Wait-ForPreviousMySqlExit {
    if (-not (Test-Path -LiteralPath $pidFile)) { return }
    $recordedProcessId = 0
    if (-not [int]::TryParse((Get-Content -Raw -LiteralPath $pidFile).Trim(), [ref]$recordedProcessId)) { return }
    $deadline = (Get-Date).AddSeconds(15)
    while ((Get-Date) -lt $deadline) {
        $previousProcess = Get-Process -Id $recordedProcessId -ErrorAction SilentlyContinue
        if (-not $previousProcess -or $previousProcess.ProcessName -ne 'mysqld') { return }
        Start-Sleep -Milliseconds 250
    }
    throw 'The previous workspace-local MySQL process has not released the data directory.'
}

$binaries = Resolve-MySqlBin -RequestedBin $MySqlBin
$wasInitialized = Test-Path -LiteralPath (Join-Path $dataDirectory 'auto.cnf')

if (-not $wasInitialized -and (Test-MySqlPort)) {
    throw 'Port 3307 is already in use; refusing to initialize a workspace-local MySQL instance there.'
}

Write-MySqlConfig -BinDirectory $binaries.Directory
if (-not $wasInitialized) {
    if ((Test-Path -LiteralPath $dataDirectory) -and (Get-ChildItem -LiteralPath $dataDirectory -Force | Select-Object -First 1)) {
        throw 'The workspace-local MySQL data directory is nonempty but not initialized.'
    }
    New-Item -ItemType Directory -Force -Path $dataDirectory | Out-Null
    Write-LocalCredentials
    try {
        Invoke-BoundedProcess -FilePath $binaries.Server -Arguments @("--defaults-file=`"$configFile`"", '--initialize-insecure') -TimeoutSeconds 90 -Description 'Workspace-local MySQL initialization' | Out-Null
    } catch {
        $resolvedRuntime = [System.IO.Path]::GetFullPath($runtimeRoot).TrimEnd('\') + '\'
        $resolvedData = [System.IO.Path]::GetFullPath($dataDirectory)
        if (-not $resolvedData.StartsWith($resolvedRuntime, [System.StringComparison]::OrdinalIgnoreCase)) {
            throw 'Refusing to clean an incomplete data directory outside the workspace runtime.'
        }
        Remove-Item -LiteralPath $resolvedData -Recurse -Force -ErrorAction SilentlyContinue
        throw
    }
}

$credentials = Read-LocalCredentials
$startedProcess = $null
if (-not (Test-MySqlPort)) {
    Wait-ForPreviousMySqlExit
    $startedProcess = Start-Process -FilePath $binaries.Server -ArgumentList "--defaults-file=`"$configFile`"" -WindowStyle Hidden -PassThru
}

try {
    if ($null -ne $startedProcess) {
        Wait-ForMySql -Process $startedProcess
    }
    if (-not (Test-Path -LiteralPath $securityMarker)) {
        $escapedRootPassword = $credentials.RootPassword.Replace("'", "''")
        try {
            Invoke-MySql -Client $binaries.Client -Username 'root' -Password $null -Sql "ALTER USER 'root'@'localhost' IDENTIFIED BY '$escapedRootPassword';" | Out-Null
        } catch {
            Invoke-MySql -Client $binaries.Client -Username $credentials.RootUsername -Password $credentials.RootPassword -Sql 'SELECT 1;' | Out-Null
        }
        Write-Utf8File -Path $securityMarker -Content 'configured'
    }
    Invoke-MySql -Client $binaries.Client -Username $credentials.RootUsername -Password $credentials.RootPassword -Sql 'SELECT 1;' | Out-Null
} catch {
    if ($null -ne $startedProcess -and -not $startedProcess.HasExited) {
        Stop-Process -Id $startedProcess.Id -Force
    }
    throw
}

$dbUrl = "jdbc:mysql://127.0.0.1:$port/${database}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"
$jwtSecret = Read-OrCreate-PortalJwtSecret
$contract = @"
`$env:DB_URL = '$dbUrl'
`$env:DB_USERNAME = '$($credentials.ApplicationUsername)'
`$env:DB_PASSWORD = '$($credentials.ApplicationPassword)'
`$env:JWT_SECRET = '$jwtSecret'
"@
Write-Utf8File -Path $contractFile -Content $contract
$env:DB_URL = $dbUrl
$env:DB_USERNAME = $credentials.ApplicationUsername
$env:DB_PASSWORD = $credentials.ApplicationPassword
$env:JWT_SECRET = $jwtSecret

[pscustomobject]@{
    MySqlBin = $binaries.Directory
    Database = $database
    DbUrl = $dbUrl
    DbUsername = $credentials.ApplicationUsername
    CredentialFile = $credentialsFile
    Initialized = -not $wasInitialized
}
