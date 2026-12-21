$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'LocalDatabase.ps1')
Push-Location $base
try {
    & (Join-Path $PSScriptRoot 'Demo.ps1') -Action Start -NoBrowser
    Set-LocalEnvironment
    $env:OFFER_CHECK_TEST_MYSQL = 'true'
    & mvn.cmd -B -ntp -f backend/pom.xml '-Dtest=*Test,*IT,CorpusEvaluation' test
    if ($LASTEXITCODE -ne 0) { throw 'Java or MySQL tests failed.' }
    & npm.cmd --prefix qa ci --no-audit --no-fund
    if ($LASTEXITCODE -ne 0) { throw 'Browser test dependencies failed to install.' }
    & npm.cmd --prefix qa test
    if ($LASTEXITCODE -ne 0) { throw 'Browser tests failed.' }
} finally { Pop-Location }
