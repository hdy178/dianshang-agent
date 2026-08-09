$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot

if (-not $env:JAVA_HOME) { throw 'JAVA_HOME must point to JDK 17' }
$java = Join-Path $env:JAVA_HOME 'bin/java.exe'
if (-not (Test-Path -LiteralPath $java)) { throw 'JAVA_HOME does not contain bin/java.exe' }
$previousErrorAction = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
$version = & $java -version 2>&1
$javaExitCode = $LASTEXITCODE
$ErrorActionPreference = $previousErrorAction
if ($javaExitCode -ne 0) { throw 'JAVA_HOME bin/java.exe failed to report its version' }
if (($version -join "`n") -notmatch 'version "17\.') { throw 'JDK 17 is required' }

$profile = if ($env:DASHSCOPE_API_KEY) { 'local' } else { 'local,agent-mock' }
Set-Location $repo
& mvn -P local -DskipTests "-Ddocker.skip=true" -pl mall-portal -am package
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }

$jar = Get-ChildItem -LiteralPath (Join-Path $repo 'mall-portal/target') `
    -Filter 'mall-portal-*.jar' | Where-Object { $_.Name -notlike '*.original' } `
    | Sort-Object LastWriteTime -Descending | Select-Object -First 1
if (-not $jar) { throw 'mall-portal executable JAR was not produced' }
& $java -jar $jar.FullName "--spring.profiles.active=$profile"
exit $LASTEXITCODE
