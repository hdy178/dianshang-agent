$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot

if (-not $env:JAVA_HOME) { throw 'JAVA_HOME must point to JDK 17' }
$java = Join-Path $env:JAVA_HOME 'bin/java.exe'
if (-not (Test-Path -LiteralPath $java)) { throw 'JAVA_HOME does not contain bin/java.exe' }
$version = & $java -version 2>&1
if (($version -join "`n") -notmatch 'version "17\.') { throw 'JDK 17 is required' }

$profile = if ($env:DASHSCOPE_API_KEY) { 'local' } else { 'local,agent-mock' }
Set-Location $repo
& mvn -P local -DskipTests=false -pl mall-portal -am spring-boot:run "-Dspring-boot.run.profiles=$profile"
exit $LASTEXITCODE
