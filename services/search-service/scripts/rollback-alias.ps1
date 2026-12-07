<#
.SYNOPSIS
    Roll the read alias back to a previous physical index.
#>
param(
    [string]$EsUri = "http://localhost:9200",
    [string]$Alias = "asp_outputs",
    [Parameter(Mandatory = $true)][string]$Target
)

$ErrorActionPreference = "Stop"

try {
    Invoke-WebRequest -Uri "$EsUri/$Target" -Method Head -UseBasicParsing | Out-Null
} catch {
    [Console]::Error.WriteLine("Rollback target not found: $Target")
    exit 3
}

$current = $null
try {
    $current = Invoke-RestMethod -Uri "$EsUri/_alias/$Alias" -Method Get -ErrorAction Stop
} catch {
    # 别名不存在时按空处理：回滚目标仍然建立为唯一读别名。
    $current = $null
}
$from = @()
if ($current) { $from = @($current.PSObject.Properties.Name) }

$actions = @()
foreach ($idx in $from) {
    if ($idx -ne $Target) {
        $actions += @{ remove = @{ index = $idx; alias = $Alias } }
    }
}
$actions += @{ add = @{ index = $Target; alias = $Alias } }

$body = @{ actions = $actions } | ConvertTo-Json -Depth 6
Invoke-RestMethod -Uri "$EsUri/_aliases" -Method Post -Body $body -ContentType "application/json" | Out-Null

Write-Host "Alias $Alias rolled back to $Target"
