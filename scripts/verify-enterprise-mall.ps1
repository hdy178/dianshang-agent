$ErrorActionPreference = 'Stop'
$repo = Split-Path -Parent $PSScriptRoot

function Assert-Http([string]$Url, [string]$Name, [int]$TimeoutSeconds = 45) {
    $deadline = (Get-Date).AddSeconds($TimeoutSeconds)
    $lastFailure = 'no response'
    do {
        try {
            $response = Invoke-WebRequest -UseBasicParsing -Uri $Url -TimeoutSec 5
            if ($response.StatusCode -eq 200) {
                Write-Output "PASS: $Name"
                return
            }
            $lastFailure = "HTTP $($response.StatusCode)"
        } catch {
            $lastFailure = $_.Exception.Message
        }
        Start-Sleep -Milliseconds 500
    } while ((Get-Date) -lt $deadline)
    throw "$Name did not become ready within $TimeoutSeconds seconds: $lastFailure"
}

& (Join-Path $repo 'scripts\mysql\Test-EnterpriseDatabase.ps1')
Assert-Http 'http://127.0.0.1:4173/' 'desktop storefront'
Assert-Http 'http://127.0.0.1:4174/agent-ui/' 'Agent workbench'
Assert-Http 'http://127.0.0.1:8085/actuator/health' 'Portal health'
Assert-Http 'http://127.0.0.1:8085/local/products/1001.jpg' 'catalog image'

$health = Invoke-RestMethod -Uri 'http://127.0.0.1:8085/actuator/health' -TimeoutSec 15
if ($health.status -ne 'UP') { throw 'Portal health is not UP.' }
Write-Output 'PASS: enterprise runtime smoke verification complete.'
