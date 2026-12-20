param(
    [ValidateSet('Start', 'Stop', 'Check')][string]$Action = 'Start',
    [switch]$NoBrowser
)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'LocalDatabase.ps1')
$jar = Join-Path $base 'backend\target\offer-check.jar'
$pidFile = Join-Path $state 'app.pid'
$origin = "http://127.0.0.1:$webPort"

function Get-LocalApp {
    if (!(Test-Path -LiteralPath $pidFile)) { return $null }
    $appId = Get-Content -LiteralPath $pidFile -TotalCount 1
    if ($appId -notmatch '^\d+$') { return $null }
    $record = Get-CimInstance Win32_Process -Filter "ProcessId = $appId" -ErrorAction SilentlyContinue
    if ($record -and $record.Name -eq 'java.exe' -and $record.CommandLine.TrimEnd().EndsWith(' -jar "' + $jar + '"')) {
        return $record
    }
    return $null
}

function Test-LocalWeb {
    try {
        $health = Invoke-RestMethod -UseBasicParsing -Uri "$origin/api/health" -TimeoutSec 3
        $configuration = Invoke-RestMethod -UseBasicParsing -Uri "$origin/api/auth/config" -TimeoutSec 3
        return ($health.service -eq 'offer-check' -and $health.status -eq 'UP' -and $configuration.demo -and $configuration.reviewerAvailable)
    } catch { return $false }
}

function Stop-LocalApp {
    $record = Get-LocalApp
    if ($record) {
        Stop-Process -Id $record.ProcessId -ErrorAction Stop
        if (Test-Path -LiteralPath $pidFile) { Remove-Item -LiteralPath $pidFile }
    }
}

function Start-LocalWeb {
    if (Get-LocalApp) {
        if (Test-LocalWeb) { return }
        throw 'OfferCheck is starting or stopped responding. Run the stop script before retrying.'
    }
    if (Test-LoopbackPort $webPort) { throw "Port $webPort is used by a different instance. No process was stopped." }
    $java = (Get-Command 'java.exe' -ErrorAction Stop).Source
    if (!(Test-Path -LiteralPath $jar)) {
        Write-Host 'This source checkout has no JAR yet. Building it once...'
        & (Join-Path $PSScriptRoot 'Build.ps1')
    }
    Write-Host '[1/2] Starting the isolated MySQL instance...'
    Start-LocalDb
    Set-LocalEnvironment
    Write-Host '[2/2] Starting OfferCheck...'
    $stdout = Join-Path $state 'app.log'
    $stderr = Join-Path $state 'error.log'
    $argLine = '-Dfile.encoding=UTF-8 -Xms64m -Xmx384m -jar "' + $jar + '"'
    $process = Start-Process -FilePath $java -ArgumentList $argLine -WindowStyle Hidden -WorkingDirectory $base -PassThru -RedirectStandardOutput $stdout -RedirectStandardError $stderr
    $process.Id | Set-Content -LiteralPath $pidFile -Encoding ASCII
    for ($n = 0; $n -lt 120; $n++) {
        if ($process.HasExited) { throw "OfferCheck failed to start. See $stdout and $stderr." }
        if ((Test-LoopbackPort $webPort) -and (Test-LocalWeb)) { return }
        Start-Sleep -Milliseconds 500
    }
    throw "Startup timed out. See $stdout."
}

if ($Action -eq 'Stop') {
    Stop-LocalApp
    Stop-LocalDb
    Write-Host 'OfferCheck stopped. Your local data has been kept.'
    exit 0
}
if ($Action -eq 'Start') { Start-LocalWeb }
if ((Get-LocalApp) -and (Test-LocalDb) -and (Test-LocalWeb)) {
    Write-Host "OfferCheck is ready at $origin/"
    if ($Action -eq 'Start' -and !$NoBrowser) { Start-Process "$origin/" }
} else {
    throw 'OfferCheck is not running in this folder.'
}
