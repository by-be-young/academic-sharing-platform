<#
.SYNOPSIS
    Switch the read alias to a rebuilt physical index (atomic _aliases call).
.PARAMETER Target
    Physical index name, must match asp_outputs_v<number>.
#>
param(
    [string]$EsUri = "http://localhost:9200",
    [string]$Alias = "asp_outputs",
    [Parameter(Mandatory = $true)][string]$Target
)

$ErrorActionPreference = "Stop"

if ($Target -notmatch "^asp_outputs_v[0-9]+$") {
    Write-Error "Illegal physical index name: $Target"
    exit 2
}

try {
    Invoke-WebRequest -Uri "$EsUri/$Target" -Method Head -UseBasicParsing | Out-Null
} catch {
    Write-Error "Target index not found: $Target"
    exit 3
}

$current = Invoke-RestMethod -Uri "$EsUri/_alias/$Alias" -Method Get -ErrorAction SilentlyContinue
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

Write-Host "Alias $Alias -> $Target done. Previous: $($from -join ',')"
if ($from.Count -gt 0) {
    Write-Host "Rollback: scripts/rollback-alias.ps1 -EsUri $EsUri -Alias $Alias -Target $($from[0])"
}
