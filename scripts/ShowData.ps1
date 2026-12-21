param([switch]$Once)
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'LocalDatabase.ps1')
[Console]::OutputEncoding = [System.Text.Encoding]::UTF8
if (!(Test-LocalDb)) { throw '请先从同一个文件夹启动职镜，然后再查看演示数据。' }
$client = Find-MySqlProgram mysql
$sql = @'
START TRANSACTION READ ONLY;
SELECT o.id, o.version,
    (CHAR_LENGTH(o.ad)>0)+(CHAR_LENGTH(o.chat)>0)+(CHAR_LENGTH(o.letter)>0),
    (SELECT COUNT(*) FROM confirmations c WHERE c.offer_id=o.id),
    (SELECT COUNT(*) FROM reviews r WHERE r.offer_id=o.id AND r.replied_at IS NULL),
    (SELECT COUNT(*) FROM reviews r WHERE r.offer_id=o.id AND r.replied_at IS NOT NULL),
    (SELECT COUNT(*) FROM reviews r WHERE r.offer_id=o.id AND r.read_at IS NOT NULL)
FROM offers o JOIN accounts a ON o.owner_id=a.id
WHERE a.login='demo-student' ORDER BY o.updated_at DESC,o.id DESC;
COMMIT;
'@

function Get-DemoSnapshot {
    if (!(Test-LocalDb)) { throw '演示数据库已停止。' }
    $config = 'snapshot-' + [Guid]::NewGuid().ToString('N') + '.cnf'
    $file = Join-Path $state $config
    $cfg = Read-LocalSettings
    Push-Location -LiteralPath $state
    try {
        @('[client]', 'user=offer_check', "password=$($cfg.app)") | Set-Content -LiteralPath $file -Encoding ASCII
        $rows = & $client "--defaults-file=$config" --protocol=tcp --host=127.0.0.1 "--port=$mysqlPort" --database=offer_check --batch --skip-column-names "--execute=$sql"
        if ($LASTEXITCODE -ne 0) { throw '查询失败，请检查本地服务。' }
        foreach ($row in $rows) {
            $v = $row.Split([char]9)
            [PSCustomObject]@{
                '报告编号' = $v[0]
                '版本' = $v[1]
                '材料数' = $v[2]
                '已确认' = $v[3]
                '待复核' = $v[4]
                '已回复' = $v[5]
                '已读' = $v[6]
            }
        }
    } finally {
        Pop-Location
        if (Test-Path -LiteralPath $file) { Remove-Item -LiteralPath $file }
    }
}

do {
    $records = @(Get-DemoSnapshot)
    Write-Host ''
    Write-Host ('职镜  |  MySQL 只读快照  |  ' + (Get-Date -Format 'HH:mm:ss')) -ForegroundColor Cyan
    Write-Host ('学生演示账号共 ' + $records.Count + ' 份报告，按更新时间排序。')
    if ($records.Count) {
        $records | Format-Table -Property @(
            @{Expression='报告编号'; Width=12}, @{Expression='版本'; Width=7},
            @{Expression='材料数'; Width=9}, @{Expression='已确认'; Width=9},
            @{Expression='待复核'; Width=9}, @{Expression='已回复'; Width=9},
            @{Expression='已读'; Width=7}
        ) | Out-Host
    }
    Write-Host '已读是已回复的子集。只展示记录数量，不展示材料和回复内容。'
    if ($Once) { break }
    $answer = Read-Host '按回车刷新，输入 Q 再回车退出'
} while ($answer -ne 'q')
