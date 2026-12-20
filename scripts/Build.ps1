$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

function Invoke-BuildStep([string]$Tool, [string[]]$Arguments) {
    & $Tool @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Tool exited with code $LASTEXITCODE" }
}

Push-Location $root
try {
    Write-Host '[1/2] Building the Vue application and local readers...'
    Invoke-BuildStep 'npm.cmd' @('--prefix','frontend','ci','--no-audit','--no-fund')
    Invoke-BuildStep 'npm.cmd' @('--prefix','frontend','run','build')
    Write-Host '[2/2] Running Java tests and packaging the Spring Boot application...'
    Invoke-BuildStep 'mvn.cmd' @('-B','-ntp','-f','backend/pom.xml','clean','package')
    Write-Host 'Build complete: backend/target/offer-check.jar'
} finally { Pop-Location }
