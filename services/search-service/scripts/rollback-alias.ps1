<#
.SYNOPSIS
    别名回滚：把别名指回上一个物理索引。
.PARAMETER Target
    要回滚到的物理索引（通常是切换前的那个）
#>
param(
    [string]$EsUri = "http://localhost:9200",
    [string]$Alias = "asp_outputs",
    [Parameter(Mandatory = $true)][string]$Target
)

$ErrorActionPreference = "Stop"

$head = Invoke-WebRequest -Uri "$EsUri/$Target" -Method Head -UseBasicParsing -ErrorAction SilentlyContinue
if (-not $head -or $head.StatusCode -ne 200) {
    Write-Error "回滚目标不存在：$Target"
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
Invoke-RestMethod -Uri "$EsUri/_aliases" -Method Post -Body $body -ContentType "application/json" | Out-Null

Write-Host "别名 $Alias 已回滚到 $Target"
