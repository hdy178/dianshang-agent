$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot

function Assert-Http([string]$Url, [string]$Name) {
    $response = Invoke-WebRequest -UseBasicParsing -Uri $Url -TimeoutSec 15
    if ($response.StatusCode -ne 200) { throw "$Name returned HTTP $($response.StatusCode)." }
    Write-Output "PASS: $Name"
}

& (Join-Path $repo 'scripts\mysql\Test-EnterpriseDatabase.ps1')
Assert-Http 'http://127.0.0.1:4173/' 'desktop storefront'
Assert-Http 'http://127.0.0.1:4174/agent-ui/' 'Agent workbench'
Assert-Http 'http://127.0.0.1:8085/actuator/health' 'Portal health'
Assert-Http 'http://127.0.0.1:8085/local/products/1001.jpg' 'catalog image'

$health = Invoke-RestMethod -Uri 'http://127.0.0.1:8085/actuator/health' -TimeoutSec 15
if ($health.status -ne 'UP') { throw 'Portal health is not UP.' }
Write-Output 'PASS: enterprise runtime smoke verification complete.'
