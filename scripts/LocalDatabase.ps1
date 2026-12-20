# Standalone Windows demo. Never connects to or modifies an existing MySQL service.
$ErrorActionPreference = 'Stop'
$base = Split-Path -Parent $PSScriptRoot
$state = Join-Path $base '.local'
$instance = Join-Path $state 'mysql'
$settingsFile = Join-Path $state 'local.json'
$mysqlPort = 23386
$webPort = 18200

function Find-MySqlProgram([string]$Program) {
    $found = Get-Command ($Program + '.exe') -ErrorAction SilentlyContinue
    if ($found) { return $found.Source }
    $candidate = Get-ChildItem -Path "$env:ProgramFiles\MySQL\MySQL Server 8*\bin\$Program.exe" -ErrorAction SilentlyContinue | Select-Object -Last 1
    if ($candidate) { return $candidate.FullName }
    throw "MySQL Server 8 is required. Could not locate $Program.exe."
}

function New-RandomLocalPassword {
    $buf = New-Object byte[] 24
    $rng = [Security.Cryptography.RandomNumberGenerator]::Create()
    try { $rng.GetBytes($buf) } finally { $rng.Dispose() }
    return 'Oc9z-' + [BitConverter]::ToString($buf).Replace('-', '')
}

function Test-LoopbackPort([int]$Port) {
    $tcp = New-Object Net.Sockets.TcpClient
    try {
        $connect = $tcp.ConnectAsync('127.0.0.1', $Port)
        return $connect.Wait(300) -and $tcp.Connected
    } catch { return $false } finally { $tcp.Close() }
}

function Read-LocalSettings {
    if (!(Test-Path -LiteralPath $settingsFile)) { throw 'Local database settings are missing.' }
    return Get-Content -LiteralPath $settingsFile -Raw -Encoding UTF8 | ConvertFrom-Json
}

function Test-LocalDb {
    if (!(Test-Path -LiteralPath $settingsFile)) { return $false }
    $tag = (Read-LocalSettings).instance
    if (!$tag -or $tag -notmatch '^[a-f0-9]{32}$') { return $false }
    $pidPath = Join-Path $state "oc-$tag.pid"
    if (!(Test-Path -LiteralPath $pidPath)) { return $false }
    $mysqlPid = Get-Content -LiteralPath $pidPath -TotalCount 1
    if ($mysqlPid -notmatch '^\d+$') { return $false }
    $proc = Get-CimInstance Win32_Process -Filter "ProcessId = $mysqlPid" -ErrorAction SilentlyContinue
    return ($proc.Name -eq 'mysqld.exe' -and $proc.CommandLine.Contains("--pid-file=../oc-$tag.pid") -and (Test-LoopbackPort $mysqlPort))
}

function Start-LocalDb {
    if (Test-LocalDb) { return }
    if (Test-LoopbackPort $mysqlPort) { throw "Local port $mysqlPort is in use. No other database was changed." }
    $mysql = Find-MySqlProgram mysqld
    $log = Join-Path $state 'mysql.log'
    $bootstrap = Join-Path $state 'init-local.sql'
    if (!(Test-Path -LiteralPath $state)) {
        $localDir = New-Item -ItemType Directory -Path $state
        $localDir.Attributes = $localDir.Attributes -bor [IO.FileAttributes]::Hidden
    }
    # Resolve paths from the process working directory. Windows MySQL's restart
    # monitor can lose Chinese characters when forwarding absolute arguments.
    $params = @('--no-defaults', '--datadir=.', '--log-error=../mysql.log')
    if (!(Test-Path -LiteralPath $settingsFile)) {
        if (Test-Path -LiteralPath $instance) { throw 'Unrecognized data directory. Preserve it and use a fresh demo directory.' }
        $cfg = @{ app = New-RandomLocalPassword; admin = New-RandomLocalPassword; instance = [guid]::NewGuid().ToString('N') }
        $cfg | ConvertTo-Json | Set-Content -LiteralPath $settingsFile -Encoding ASCII
        $sql = @(
            "ALTER USER 'root'@'localhost' IDENTIFIED BY '$($cfg.admin)';",
            "CREATE DATABASE IF NOT EXISTS offer_check CHARACTER SET utf8mb4 COLLATE utf8mb4_0900_ai_ci;",
            "CREATE USER IF NOT EXISTS 'offer_check'@'127.0.0.1' IDENTIFIED BY '$($cfg.app)';",
            "GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, INDEX, REFERENCES ON offer_check.* TO 'offer_check'@'127.0.0.1';"
        )
        $sql | Set-Content -LiteralPath $bootstrap -Encoding ASCII
    }
    $cfg = Read-LocalSettings
    if (!$cfg.instance) {
        $cfg | Add-Member -NotePropertyName instance -NotePropertyValue ([guid]::NewGuid().ToString('N'))
        $cfg | ConvertTo-Json | Set-Content -LiteralPath $settingsFile -Encoding ASCII
    }
    if ($cfg.instance -notmatch '^[a-f0-9]{32}$') { throw 'Invalid instance identifier.' }
    if (!(Test-Path -LiteralPath (Join-Path $instance 'mysql'))) {
        if (!(Test-Path -LiteralPath $bootstrap)) { throw 'Database files are missing. Do not modify the existing data directory.' }
        Write-Host 'Initializing a local MySQL sandbox (first run only)...'
        if (!(Test-Path -LiteralPath $instance)) { New-Item -ItemType Directory -Path $instance | Out-Null }
        $created = Start-Process -FilePath $mysql -ArgumentList ($params + '--initialize-insecure') -WorkingDirectory $instance -WindowStyle Hidden -PassThru -Wait
        if ($created.ExitCode -ne 0) { throw "Failed to initialize MySQL. Check $log." }
    }
    $params += @("--port=$mysqlPort", '--bind-address=127.0.0.1', '--mysqlx=OFF', '--skip-log-bin',
        '--innodb-buffer-pool-size=64M', '--performance-schema=OFF', '--max-connections=32',
        "--pid-file=../oc-$($cfg.instance).pid")
    if (Test-Path -LiteralPath $bootstrap) { $params += '--init-file=../init-local.sql' }
    $dbProcess = Start-Process -FilePath $mysql -ArgumentList $params -WorkingDirectory $instance -WindowStyle Hidden -PassThru
    for ($i=0; $i -lt 100; $i++) {
        Start-Sleep -Milliseconds 400
        if ($dbProcess.HasExited) { throw "MySQL exited. Check $log." }
        if (Test-LoopbackPort $mysqlPort) {
            if (!(Test-LocalDb)) { throw 'Instance identity check failed.' }
            $cfg = Read-LocalSettings
            $checkFile = Join-Path $state 'verify.cnf'
            Push-Location -LiteralPath $state
            try {
                @('[client]', 'user=offer_check', "password=$($cfg.app)") | Set-Content -LiteralPath $checkFile -Encoding ASCII
                $client = Find-MySqlProgram mysql
                & $client '--defaults-file=verify.cnf' --protocol=tcp --host=127.0.0.1 "--port=$mysqlPort" --database=offer_check --execute="SELECT 1" | Out-Null
                if ($LASTEXITCODE -ne 0) { throw "MySQL startup check failed. Check $log." }
            } finally {
                Pop-Location
                if (Test-Path -LiteralPath $checkFile) { Remove-Item -LiteralPath $checkFile }
            }
            if (Test-Path -LiteralPath $bootstrap) { Remove-Item -LiteralPath $bootstrap }
            return
        }
    }
    throw "MySQL startup timed out. Check $log."
}

function Set-LocalEnvironment {
    $cfg = Read-LocalSettings
    $env:DB_URL = "jdbc:mysql://127.0.0.1:$mysqlPort/offer_check?connectionTimeZone=Asia/Shanghai&characterEncoding=UTF-8&sslMode=DISABLED&allowPublicKeyRetrieval=true"
    $env:DB_USER = 'offer_check'
    $env:DB_PASSWORD = $cfg.app
    $env:APP_DEMO = 'true'
    $env:APP_REGISTRATION = 'true'
    $env:APP_BIND = '127.0.0.1'
    $env:APP_PORT = [string]$webPort
    $env:REVIEWER_PASSWORD = ''
    $env:REVIEWER_LOGIN = 'mentor'
}

function Stop-LocalDb {
    if (!(Test-LocalDb)) { return }
    $admin = Find-MySqlProgram mysqladmin
    $cfg = Read-LocalSettings
    $config = Join-Path $state 'shutdown.cnf'
    Push-Location -LiteralPath $state
    try {
        @('[client]', 'user=root', "password=$($cfg.admin)") | Set-Content -LiteralPath $config -Encoding ASCII
        & $admin '--defaults-file=shutdown.cnf' --protocol=tcp --host=127.0.0.1 "--port=$mysqlPort" shutdown
        if ($LASTEXITCODE -ne 0) { throw 'Could not shut down the demo database.' }
    } finally {
        Pop-Location
        if (Test-Path -LiteralPath $config) { Remove-Item -LiteralPath $config }
    }
}
