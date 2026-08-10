[CmdletBinding()]
param(
    [string]$MySqlBin,
    [switch]$ForceLocal
)

Set-StrictMode -Version Latest
$ErrorActionPreference = 'Stop'

$repoRoot = (Resolve-Path (Join-Path $PSScriptRoot '..\..')).Path
$startScript = Join-Path $PSScriptRoot 'Start-EnterpriseMySql.ps1'
$sqlFile = Join-Path $repoRoot 'document\sql\mall.sql'
$runtimeCredentialsFile = Join-Path $env:LOCALAPPDATA 'MallEnterprise\mysql-enterprise\credentials.psd1'
$database = 'mall_enterprise'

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
            $detail = $stderr.Trim()
            if ([string]::IsNullOrWhiteSpace($detail)) {
                throw "$Description failed with exit code $exitCode."
            }
            throw "$Description failed: $detail"
        }
        return $stdout.TrimEnd()
    } finally {
        if ($null -ne $inputStream) {
            $inputStream.Dispose()
        }
    }
}

function Invoke-MySql {
    param(
        [string]$Client,
        [string]$ServerHost,
        [int]$Port,
        [string]$Username,
        [AllowNull()][string]$Password,
        [string]$Sql
    )

    $previousPassword = $env:MYSQL_PWD
    try {
        if ($null -eq $Password) {
            Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
        } else {
            $env:MYSQL_PWD = $Password
        }
        $output = & $Client --protocol=TCP "--host=$ServerHost" "--port=$Port" "--user=$Username" --connect-timeout=5 --batch --skip-column-names --silent --execute=$Sql
        if ($LASTEXITCODE -ne 0) {
            throw 'MySQL command failed.'
        }
        return $output
    } finally {
        if ($null -eq $previousPassword) {
            Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
        } else {
            $env:MYSQL_PWD = $previousPassword
        }
    }
}

function Invoke-MySqlImport {
    param(
        [string]$Client,
        [string]$ServerHost,
        [int]$Port,
        [string]$Username,
        [string]$Password
    )

    $previousPassword = $env:MYSQL_PWD
    try {
        $env:MYSQL_PWD = $Password
        Invoke-BoundedProcess -FilePath $Client -Arguments @(
            '--protocol=TCP', "--host=$ServerHost", "--port=$Port", "--user=$Username",
            '--connect-timeout=5', '--default-character-set=utf8mb4', "--database=$database"
        ) -TimeoutSeconds 55 -Description 'Legacy mall.sql import' -StandardInputPath $sqlFile | Out-Null
    } finally {
        if ($null -eq $previousPassword) {
            Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue
        } else {
            $env:MYSQL_PWD = $previousPassword
        }
    }
}

function Resolve-MySqlClient {
    param([string]$RequestedBin)

    $candidates = @()
    if (-not [string]::IsNullOrWhiteSpace($RequestedBin)) {
        $candidates += $RequestedBin
    }
    $candidates += 'C:\Program Files\MySQL\MySQL Server 8.0\bin'
    foreach ($candidate in $candidates) {
        $client = Join-Path $candidate 'mysql.exe'
        if (Test-Path -LiteralPath $client) {
            return $client
        }
    }
    throw 'MySQL 8 mysql.exe was not found.'
}

function ConvertTo-SqlLiteral {
    param([string]$Value)
    return $Value.Replace('\', '\\').Replace("'", "''")
}

function Assert-ApplicationUsername {
    param([string]$Username)
    if ($Username -notmatch '^[A-Za-z][A-Za-z0-9_]{0,31}$') {
        throw 'DB_USERNAME must be a MySQL identifier containing only letters, numbers, and underscores.'
    }
}

if (-not (Test-Path -LiteralPath $sqlFile)) {
    throw 'document/sql/mall.sql was not found.'
}

$context = $null
if (-not $ForceLocal) {
    $adminPassword = $env:MYSQL_ADMIN_PASSWORD
    if ([string]::IsNullOrWhiteSpace($adminPassword) -and -not [string]::IsNullOrWhiteSpace($env:MYSQL_ROOT_PASSWORD) -and $env:MYSQL_ROOT_PASSWORD -notmatch '^replace-with-') {
        $adminPassword = $env:MYSQL_ROOT_PASSWORD
    }

    if (-not [string]::IsNullOrWhiteSpace($adminPassword)) {
        $adminHost = if ([string]::IsNullOrWhiteSpace($env:MYSQL_ADMIN_HOST)) { '127.0.0.1' } else { $env:MYSQL_ADMIN_HOST }
        $adminPort = if ([string]::IsNullOrWhiteSpace($env:MYSQL_ADMIN_PORT)) { 3306 } else { [int]$env:MYSQL_ADMIN_PORT }
        $adminUsername = if ([string]::IsNullOrWhiteSpace($env:MYSQL_ADMIN_USERNAME)) { 'root' } else { $env:MYSQL_ADMIN_USERNAME }
        $applicationUsername = if ([string]::IsNullOrWhiteSpace($env:DB_USERNAME)) { 'mall_app' } else { $env:DB_USERNAME }
        $applicationPassword = $env:DB_PASSWORD
        Assert-ApplicationUsername -Username $applicationUsername
        if ([string]::IsNullOrWhiteSpace($applicationPassword) -or $applicationPassword -match '^replace-with-') {
            throw 'DB_PASSWORD must be supplied when bootstrapping a system MySQL instance.'
        }

        $client = Resolve-MySqlClient -RequestedBin $MySqlBin
        try {
            Invoke-MySql -Client $client -ServerHost $adminHost -Port $adminPort -Username $adminUsername -Password $adminPassword -Sql 'SELECT 1;' | Out-Null
            $context = [pscustomobject]@{
                Client = $client; Host = $adminHost; Port = $adminPort; RootUsername = $adminUsername; RootPassword = $adminPassword
                ApplicationUsername = $applicationUsername; ApplicationPassword = $applicationPassword; Local = $false
            }
        } catch {
            Write-Warning 'Supplied MySQL credentials were not accepted; using the workspace-local instance instead.'
            $context = $null
        }
    }
}

if ($null -eq $context) {
    $startArguments = @{}
    if (-not [string]::IsNullOrWhiteSpace($MySqlBin)) {
        $startArguments.MySqlBin = $MySqlBin
    }
    $local = & $startScript @startArguments
    $credentials = Import-PowerShellDataFile -LiteralPath $runtimeCredentialsFile
    $context = [pscustomobject]@{
        Client = Join-Path $local.MySqlBin 'mysql.exe'; Host = '127.0.0.1'; Port = [int]$credentials.Port
        RootUsername = $credentials.RootUsername; RootPassword = $credentials.RootPassword
        ApplicationUsername = $credentials.ApplicationUsername; ApplicationPassword = $credentials.ApplicationPassword; Local = $true
    }
}

$escapedUsername = ConvertTo-SqlLiteral -Value $context.ApplicationUsername
$escapedPassword = ConvertTo-SqlLiteral -Value $context.ApplicationPassword
$bootstrapSql = @"
CREATE DATABASE IF NOT EXISTS ``$database`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
ALTER DATABASE ``$database`` CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;
CREATE USER IF NOT EXISTS '$escapedUsername'@'127.0.0.1' IDENTIFIED BY '$escapedPassword';
ALTER USER '$escapedUsername'@'127.0.0.1' IDENTIFIED BY '$escapedPassword';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, REFERENCES, CREATE TEMPORARY TABLES, LOCK TABLES ON ``$database``.* TO '$escapedUsername'@'127.0.0.1';
GRANT SELECT ON performance_schema.user_variables_by_thread TO '$escapedUsername'@'127.0.0.1';
FLUSH PRIVILEGES;
"@
Invoke-MySql -Client $context.Client -ServerHost $context.Host -Port $context.Port -Username $context.RootUsername -Password $context.RootPassword -Sql $bootstrapSql | Out-Null

$coreTableCount = [int]((Invoke-MySql -Client $context.Client -ServerHost $context.Host -Port $context.Port -Username $context.RootUsername -Password $context.RootPassword -Sql "SELECT COUNT(*) FROM information_schema.tables WHERE table_schema='$database' AND table_name IN ('pms_product', 'oms_order', 'ums_member');") | Select-Object -First 1)
if ($coreTableCount -ne 3) {
    Invoke-MySqlImport -Client $context.Client -ServerHost $context.Host -Port $context.Port -Username $context.RootUsername -Password $context.RootPassword
}

$nonUtf8Tables = @(Invoke-MySql -Client $context.Client -ServerHost $context.Host -Port $context.Port -Username $context.RootUsername -Password $context.RootPassword -Sql "SELECT table_name FROM information_schema.tables WHERE table_schema='$database' AND table_type='BASE TABLE' AND table_collation NOT LIKE 'utf8mb4%';")
foreach ($table in $nonUtf8Tables) {
    if ($table -notmatch '^[A-Za-z0-9_]+$') {
        throw 'Unexpected table identifier returned from MySQL metadata.'
    }
    Invoke-MySql -Client $context.Client -ServerHost $context.Host -Port $context.Port -Username $context.RootUsername -Password $context.RootPassword -Sql ('ALTER TABLE `{0}`.`{1}` CONVERT TO CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;' -f $database, $table) | Out-Null
}

$dbUrl = "jdbc:mysql://$($context.Host):$($context.Port)/${database}?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true"
$env:DB_URL = $dbUrl
$env:DB_USERNAME = $context.ApplicationUsername
$env:DB_PASSWORD = $context.ApplicationPassword

[pscustomobject]@{
    Database = $database
    DbUrl = $dbUrl
    DbUsername = $context.ApplicationUsername
    Runtime = if ($context.Local) { 'workspace-local' } else { 'supplied-credentials' }
    ImportedLegacySchema = $coreTableCount -ne 3
}
