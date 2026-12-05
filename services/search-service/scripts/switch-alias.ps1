<#
.SYNOPSIS
    索引别名切换（重建完成后的原子切换）。
.DESCRIPTION
    对应 C1-05 交付物「别名切换脚本」。执行前应已完成：新索引全量写入 + 抽样校验。
    失败时脚本以非零码退出，别名保持不变；可用 rollback-alias.ps1 回滚。
.PARAMETER EsUri
    ES 地址，例如 http://localhost:9200
.PARAMETER Alias
    逻辑别名，默认 asp_outputs
.PARAMETER Target
    目标物理索引，须匹配 asp_outputs_v<数字>
#>
param(
    [string]$EsUri = "http://localhost:9200",
    [string]$Alias = "asp_outputs",
    [Parameter(Mandatory = $true)][string]$Target
)

$ErrorActionPreference = "Stop"

if ($Target -notmatch '^asp_outputs_v\d+$') {
    Write-Error "非法物理索引名：$Target（应形如 asp_outputs_v2）"
    exit 2
}

$head = Invoke-WebRequest -Uri "$EsUri/$Target" -Method Head -UseBasicParsing -ErrorAction SilentlyContinue
if (-not $head -or $head.StatusCode -ne 200) {
    Write-Error "目标索引不存在：$Target"
    exit 3
}

$current = (Invoke-RestMethod -Uri "$EsUri/_alias/$Alias" -Method Get -ErrorAction SilentlyContinue)
$from = @()
if ($current) { $from = $current.PSObject.Properties.Name }

$actions = @()
foreach ($idx in $from) {
    if ($idx -ne $Target) {
        $actions += @{ remove = @{ index = $idx; alias = $Alias } }
    }
}
$actions += @{ add = @{ index = $Target; alias = $Alias } }

$body = @{ actions = $actions } | ConvertTo-Json -Depth 6
$resp = Invoke-RestMethod -Uri "$EsUri/_aliases" -Method Post -Body $body -ContentType "application/json"

Write-Host "别名 $Alias -> $Target 切换完成（原：$($from -join ',')）"
Write-Host "回滚命令：.\rollback-alias.ps1 -EsUri $EsUri -Alias $Alias -Target $($from -join ',')"
