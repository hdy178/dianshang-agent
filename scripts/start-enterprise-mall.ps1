param(
    [switch]$SkipBuild
)

$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot
$runtime = Join-Path $repo '.runtime\enterprise-mall'
$pidFile = Join-Path $runtime 'processes.json'
$databaseEnv = Join-Path $env:LOCALAPPDATA 'MallEnterprise\mysql-enterprise\enterprise-env.ps1'

function Import-ConfiguredEnvironment([string]$Name) {
    $userValue = [Environment]::GetEnvironmentVariable($Name, 'User')
    $machineValue = [Environment]::GetEnvironmentVariable($Name, 'Machine')
    if ($userValue) { Set-Item -Path "Env:$Name" -Value $userValue }
    elseif (-not (Get-Item -Path "Env:$Name" -ErrorAction SilentlyContinue) -and $machineValue) {
        Set-Item -Path "Env:$Name" -Value $machineValue
    }
}

function Resolve-JavaHome {
    $candidates = [System.Collections.Generic.List[string]]::new()
    if ($env:JAVA_HOME) { $candidates.Add($env:JAVA_HOME) }
    Get-ChildItem 'HKLM:\SOFTWARE\JavaSoft\JDK' -ErrorAction SilentlyContinue |
        Sort-Object PSChildName |
        ForEach-Object {
            $configuredJavaHome = (Get-ItemProperty $_.PSPath -ErrorAction SilentlyContinue).JavaHome
            if ($configuredJavaHome) { $candidates.Add($configuredJavaHome) }
        }
    $javaCommand = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($javaCommand) { $candidates.Add((Split-Path -Parent (Split-Path -Parent $javaCommand.Source))) }

    foreach ($candidate in $candidates) {
        $resolvedJavaHome = $candidate
        if ($resolvedJavaHome -match '(?i)\\bin\\javaw?\.exe$') {
            $resolvedJavaHome = Split-Path -Parent (Split-Path -Parent $resolvedJavaHome)
        }
        if (Test-Path -LiteralPath (Join-Path $resolvedJavaHome 'bin\java.exe')) { return $resolvedJavaHome }
    }
    throw 'JDK 17 or newer was not found. Configure JAVA_HOME to a JDK directory.'
}

function Test-WorkspaceProcess([int]$Port, $Process) {
    if (-not $Process -or -not $Process.CommandLine) { return $false }
    if ($Process.CommandLine.Contains($repo)) { return $true }
    return $Port -eq 8085 -and $Process.Name -eq 'java.exe' -and
        $Process.CommandLine -match '(?i)mall-portal[\\/]target[\\/]mall-portal-[^ ]+\.jar'
}

function Stop-WorkspaceListener([int]$Port) {
    $listeners = Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue
    foreach ($listener in $listeners) {
        $process = Get-CimInstance Win32_Process -Filter "ProcessId=$($listener.OwningProcess)" -ErrorAction SilentlyContinue
        if (Test-WorkspaceProcess $Port $process) {
            Stop-Process -Id $listener.OwningProcess -Force -ErrorAction SilentlyContinue
        } elseif ($process) {
            throw "Port $Port is used by a process outside this workspace (PID $($listener.OwningProcess))."
        }
    }
}

function Wait-Listener([int]$Port, [System.Diagnostics.Process]$Process, [int]$TimeoutSeconds = 90) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    do {
        if (Get-NetTCPConnection -State Listen -LocalPort $Port -ErrorAction SilentlyContinue) { return }
        if ($Process.HasExited) { throw "Process $($Process.Id) exited before port $Port became ready." }
        Start-Sleep -Milliseconds 500
    } while ((Get-Date) -lt $deadline)
    throw "Port $Port did not become ready within $TimeoutSeconds seconds."
}

function Wait-Http([string]$Url, [System.Diagnostics.Process]$Process, [int]$TimeoutSeconds = 120) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    do {
        if ($Process.HasExited) {
            throw "Process $($Process.Id) exited before $Url became ready."
        }
        try {
            $response = Invoke-WebRequest -UseBasicParsing -Uri $Url -TimeoutSec 3
            if ($response.StatusCode -eq 200) { return }
        } catch {
            Start-Sleep -Milliseconds 500
        }
    } while ((Get-Date) -lt $deadline)
    throw "$Url did not become healthy within $TimeoutSeconds seconds."
}

if (-not (Test-Path -LiteralPath $databaseEnv)) {
    & (Join-Path $repo 'scripts\mysql\Initialize-EnterpriseMall.ps1')
}
& (Join-Path $repo 'scripts\mysql\Start-EnterpriseMySql.ps1')
. $databaseEnv

foreach ($name in @(
    'DASHSCOPE_API_KEY', 'DASHSCOPE_BASE_URL', 'DASHSCOPE_MODEL',
    'JWT_SECRET', 'MALL_CORS_ALLOWED_ORIGINS', 'MALL_SMS_PROVIDER',
    'MALL_SMS_EXPOSE_CODE', 'MALL_SMS_COOLDOWN_SECONDS',
    'ALIYUN_SMS_ACCESS_KEY_ID', 'ALIYUN_SMS_ACCESS_KEY_SECRET',
    'ALIYUN_SMS_ENDPOINT', 'ALIYUN_SMS_SIGN_NAME', 'ALIYUN_SMS_TEMPLATE_CODE'
)) {
    Import-ConfiguredEnvironment $name
}
if (-not $env:DASHSCOPE_API_KEY) { throw 'DASHSCOPE_API_KEY is not configured in the process, user or machine environment.' }
if (-not $env:JWT_SECRET -or $env:JWT_SECRET.Length -lt 32) { throw 'JWT_SECRET must contain at least 32 characters.' }
if (-not $env:DASHSCOPE_BASE_URL) { $env:DASHSCOPE_BASE_URL = 'https://dashscope.aliyuncs.com/compatible-mode' }
if (-not $env:DASHSCOPE_MODEL) { $env:DASHSCOPE_MODEL = 'qwen-plus' }
if (-not $env:MALL_SMS_PROVIDER) { $env:MALL_SMS_PROVIDER = 'sandbox' }
if ($env:MALL_SMS_PROVIDER -eq 'aliyun') {
    foreach ($requiredSmsSetting in @(
        'ALIYUN_SMS_ACCESS_KEY_ID', 'ALIYUN_SMS_ACCESS_KEY_SECRET',
        'ALIYUN_SMS_SIGN_NAME', 'ALIYUN_SMS_TEMPLATE_CODE'
    )) {
        if (-not (Get-Item -Path "Env:$requiredSmsSetting" -ErrorAction SilentlyContinue)) {
            throw "$requiredSmsSetting is required when MALL_SMS_PROVIDER=aliyun."
        }
    }
    $env:MALL_SMS_EXPOSE_CODE = 'false'
}
$env:VITE_AGENT_MODEL_LABEL = $env:DASHSCOPE_MODEL
$env:VITE_API_BASE_URL = 'http://127.0.0.1:8085'
$env:VITE_LOCAL_CATALOG = 'false'
$env:VITE_APP_DEBUG = 'false'
$env:VITE_USE_ALIPAY = 'false'
$env:JAVA_HOME = Resolve-JavaHome

$java = Join-Path $env:JAVA_HOME 'bin\java.exe'
$pnpm = (Get-Command pnpm.cmd -ErrorAction Stop).Source

New-Item -ItemType Directory -Path $runtime -Force | Out-Null
foreach ($port in @(8085, 4173, 4174)) { Stop-WorkspaceListener $port }
Start-Sleep -Milliseconds 600

Set-Location $repo
if (-not $SkipBuild) {
    & mvn -pl mall-agent -am -DskipTests install
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    & mvn -pl mall-portal -am -DskipTests '-Ddocker.skip=true' package
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    & $pnpm --dir mall-agent-web build
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
    & $pnpm --dir mall-app-web build:h5
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
}

$jar = Get-ChildItem -LiteralPath (Join-Path $repo 'mall-portal\target') -Filter 'mall-portal-*.jar' |
    Where-Object Name -NotLike '*.original' | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $jar) { throw 'mall-portal executable JAR was not produced.' }

$backend = Start-Process -FilePath $java -WorkingDirectory $repo -WindowStyle Hidden -PassThru `
    -ArgumentList @('-jar', $jar.FullName, '--spring.profiles.active=enterprise-local') `
    -RedirectStandardOutput (Join-Path $runtime 'backend.out.log') `
    -RedirectStandardError (Join-Path $runtime 'backend.err.log')
$storefront = Start-Process -FilePath $pnpm -WorkingDirectory (Join-Path $repo 'mall-app-web') `
    -WindowStyle Hidden -PassThru -ArgumentList @('dev:h5', '--host', '127.0.0.1', '--port', '4173') `
    -RedirectStandardOutput (Join-Path $runtime 'storefront.out.log') `
    -RedirectStandardError (Join-Path $runtime 'storefront.err.log')
$agent = Start-Process -FilePath $pnpm -WorkingDirectory (Join-Path $repo 'mall-agent-web') `
    -WindowStyle Hidden -PassThru -ArgumentList @('dev', '--host', '127.0.0.1', '--port', '4174') `
    -RedirectStandardOutput (Join-Path $runtime 'agent.out.log') `
    -RedirectStandardError (Join-Path $runtime 'agent.err.log')

@{
    backend = $backend.Id
    storefront = $storefront.Id
    agent = $agent.Id
    startedAt = (Get-Date).ToString('o')
} | ConvertTo-Json | Set-Content -LiteralPath $pidFile -Encoding UTF8

Wait-Listener 8085 $backend 120
Wait-Listener 4173 $storefront 60
Wait-Listener 4174 $agent 60
Wait-Http 'http://127.0.0.1:8085/actuator/health' $backend 120
Wait-Http 'http://127.0.0.1:4173/' $storefront 30
Wait-Http 'http://127.0.0.1:4174/agent-ui/' $agent 30

Write-Output 'Mall Enterprise is running:'
Write-Output '  Storefront: http://127.0.0.1:4173/'
Write-Output '  Agent UI:   http://127.0.0.1:4174/agent-ui/'
Write-Output '  Portal API: http://127.0.0.1:8085/'
