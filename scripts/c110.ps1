[CmdletBinding()]
param(
    [Parameter(Mandatory)][ValidateSet('prepare','resume','config','up','test','status','reset','down')][string]$Action,
    [ValidatePattern('^c110-[a-f0-9]{12}$')][string]$Project
)
$ErrorActionPreference = 'Stop'
$root = (Resolve-Path (Join-Path $PSScriptRoot '..')).Path
$workspace = Join-Path $root 'build/c110'
if (-not $Project) {
    if ($Action -ne 'prepare') { throw '请传入 prepare 返回的隔离项目名。' }
    $Project = 'c110-' + [Guid]::NewGuid().ToString('N').Substring(0, 12)
}
$run = Join-Path $workspace $Project
$environment = Join-Path $run 'acceptance.env'
$manifest = Join-Path $run 'inputs.json'
$pendingManifest = Join-Path $run 'evidence/inputs.json'
$compose = Join-Path $root 'infra/compose/acceptance.yaml'
$refs = @()

function Invoke-Checked {
    param([string]$Program, [string[]]$Arguments)
    & $Program @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Program failed with exit code $LASTEXITCODE" }
}

function Invoke-Compose {
    param([string[]]$Arguments)
    Invoke-Checked 'docker' (@('compose','--project-name',$Project,'--env-file',$environment,'-f',$compose) + $Arguments)
}

function Archive-TestEvidence {
    $directory = Join-Path $run 'evidence'
    $current = @('junit.xml','trace.jsonl','index-consumer.log') |
        ForEach-Object { Join-Path $directory $_ } |
        Where-Object { Test-Path -LiteralPath $_ -PathType Leaf }
    if ($current) {
        $previous = Join-Path $directory ('run-' + [DateTime]::UtcNow.ToString('yyyyMMdd-HHmmss-fff'))
        New-Item -ItemType Directory $previous | Out-Null
        foreach ($file in $current) { Move-Item -LiteralPath $file -Destination $previous }
    }
}

function Get-RandomValue([int]$Bytes = 24) {
    $buffer = [byte[]]::new($Bytes)
    [Security.Cryptography.RandomNumberGenerator]::Fill($buffer)
    return [Convert]::ToHexString($buffer).ToLowerInvariant()
}

function Copy-Into([string]$From, [string]$To) {
    New-Item -ItemType Directory -Force (Split-Path $To) | Out-Null
    Copy-Item -LiteralPath $From -Destination $To -Force
}

function Package-Inputs($SourceRecord) {
    Push-Location (Join-Path $run 'source/services')
    try {
        Invoke-Checked '.\mvnw.cmd' @('-B','-Daether.connector.requestTimeout=45000',
            '-pl','gateway,auth-service,scholar-service,output-service,search-service,admin-service','-am',
            '-Dmaven.test.skip=true','package')
        foreach ($module in @('gateway','auth-service','scholar-service','output-service','search-service','admin-service')) {
            Copy-Into (Join-Path (Get-Location) "$module/target/$module-0.1.0-SNAPSHOT.jar") (Join-Path $run "jars/$module.jar")
        }
    } finally { Pop-Location }
    $SourceRecord | ConvertTo-Json -Depth 7 | Set-Content -Encoding utf8 $manifest
    Write-Output "C110_PROJECT=$Project"
}

function Apply-Upstream {
    $upstreamInputs = @()
    $upstream = Join-Path $workspace 'upstream'
    if (!(Test-Path -LiteralPath (Join-Path $upstream '.git'))) {
        New-Item -ItemType Directory -Force $upstream | Out-Null
        Invoke-Checked 'git' @('-C',$upstream,'init','--quiet')
    }
    $origin = Invoke-Checked 'git' @('-C',$root,'remote','get-url','origin')
    foreach ($ref in $refs) {
        $name = 'refs/c110/' + $ref.Name
        $sha = & git -C $upstream rev-parse --verify --quiet $name
        if ($LASTEXITCODE -ne 0 -or $sha -ne $ref.Commit) {
            Invoke-Checked 'git' @('-C',$upstream,'fetch','--no-tags','--depth=1',$origin,"+$($ref.Commit):$name") | Write-Host
        }
        $sha = Invoke-Checked 'git' @('-C',$upstream,'rev-parse',$name)
        if ($sha -ne $ref.Commit) { throw "验收期望固定提交 $($ref.Commit)。" }
        $selection = if ($ref.Name -eq 'c1-02') {
            @('services/auth-service','services/commons','services/gateway')
        } else {
            @('services/output-service','services/scholar-service/src/main/java',
                'services/commons/src/main/java/com/asp/commons/http/PublicSourceUrl.java',
                'data-plane/etl/index/references.py')
        }
        $archive = Join-Path $run ($ref.Name + '.zip')
        Invoke-Checked 'git' (@('-C',$upstream,'archive','--format=zip',"--output=$archive",$sha,'--') + $selection)
        Expand-Archive -LiteralPath $archive -DestinationPath (Join-Path $run 'source') -Force
        $upstreamInputs += @{ branch=$ref.Branch; commit=$sha; paths=$selection }
    }
    return $upstreamInputs
}

function Prepare-Inputs {
    if (Test-Path -LiteralPath $run) { throw '此隔离项目已有本地记录，请使用新项目名。' }
    foreach ($kind in @('ps','volume ls','network ls')) {
        $argsForKind = $kind.Split(' ')
        if ($kind -eq 'ps') { $argsForKind += '-a' }
        $existing = Invoke-Checked 'docker' ($argsForKind + @('-q','--filter',"label=com.docker.compose.project=$Project"))
        if ($existing) { throw 'Docker 中已有同名项目资源，请使用新项目名。' }
    }
    foreach ($folder in @('source','jars','db','evidence')) {
        New-Item -ItemType Directory -Force (Join-Path $run $folder) | Out-Null
    }

    # 只装配当前工作区的服务文件与远端固定版本。Git 分支和索引留在原工作区。
    $files = @(Invoke-Checked 'git' @('-C',$root,'-c','core.quotePath=false','ls-files','--cached','--others','--exclude-standard','--','services','data-plane','tests') |
        Sort-Object -Unique)
    foreach ($file in $files) {
        $src = Join-Path $root $file
        if (Test-Path -LiteralPath $src -PathType Leaf) { Copy-Into $src (Join-Path $run "source/$file") }
    }
    $upstreamInputs = @(Apply-Upstream)

    $migration = 'services/scholar-service/db/migration/V2__claim_workflow.sql'
    Copy-Into (Join-Path $root 'infra/db/migration/V1__baseline.sql') (Join-Path $run 'db/01-baseline.sql')
    Copy-Into (Join-Path $root $migration) (Join-Path $run 'db/02-claims.sql')
    Copy-Into (Join-Path $root 'tests/integration/admin-fixture.json') (Join-Path $run 'admin-fixture.json')
    $claimFiles = foreach ($file in $files) {
        if ($file.StartsWith('services/scholar-service/') -and (Test-Path -LiteralPath (Join-Path $root $file) -PathType Leaf)) {
            @{ path=$file; sha256=(Get-FileHash -LiteralPath (Join-Path $root $file) -Algorithm SHA256).Hash.ToLowerInvariant() }
        }
    }
    $head = Invoke-Checked 'git' @('-C',$root,'rev-parse','HEAD')
    $sourceRecord = @{ project=$Project; baseCommit=$head; upstream=$upstreamInputs; scholarWorktree=$claimFiles }
    $sourceRecord | ConvertTo-Json -Depth 7 | Set-Content -Encoding utf8 $pendingManifest

    $rsa = [Security.Cryptography.RSA]::Create(2048)
    try {
        $private = [Convert]::ToBase64String($rsa.ExportPkcs8PrivateKey())
        $public = [Convert]::ToBase64String($rsa.ExportSubjectPublicKeyInfo())
    } finally { $rsa.Dispose() }
    $lines = @(
        ('C110_BUILD_DIR=' + $run.Replace('\','/')),
        ('C110_JAVA_DOCKERFILE=' + (Join-Path $root 'infra/compose/acceptance/java.Dockerfile').Replace('\','/')),
        ('C110_DB_PASSWORD=' + (Get-RandomValue)),
        ('C110_DB_ROOT_PASSWORD=' + (Get-RandomValue)),
        ('C110_MQ_PASSWORD=' + (Get-RandomValue)),
        ('C110_OSS_PASSWORD=' + (Get-RandomValue)),
        ('C110_ACCOUNT_PASSWORD=' + (Get-RandomValue)),
        ('C110_AUTH_SERVICE_KEY=' + (Get-RandomValue 32)),
        ('C110_CLAIM_KEY=' + [Convert]::ToBase64String([Convert]::FromHexString((Get-RandomValue 32)))),
        ('C110_AUTH_PRIVATE=' + $private),
        ('C110_AUTH_PUBLIC=' + $public),
        ('C110_SEARCH_CURSOR_KEY=' + [Convert]::ToBase64String([Convert]::FromHexString((Get-RandomValue 32)))),
        ('C110_AUTH_SECRET=' + [Convert]::ToBase64String([Convert]::FromHexString((Get-RandomValue 32))))
    )
    $lines | Set-Content -Encoding utf8 $environment

    Package-Inputs $sourceRecord
}

if ($Action -eq 'prepare') {
    Prepare-Inputs
    return
}
if ($Action -eq 'resume') {
    if ((Test-Path -LiteralPath $manifest) -or !(Test-Path -LiteralPath $environment -PathType Leaf)) {
        throw 'resume 仅适用于已生成配置且尚未完成打包的项目。'
    }
    $pending = Get-Content -LiteralPath $pendingManifest -Raw | ConvertFrom-Json
    if ($pending.project -ne $Project) { throw '隔离项目清单与参数不一致。' }
    $pending.upstream = @(Apply-Upstream)
    $pending | ConvertTo-Json -Depth 7 | Set-Content -Encoding utf8 $pendingManifest
    Package-Inputs $pending
    return
}
if (!(Test-Path -LiteralPath $manifest -PathType Leaf) -or !(Test-Path -LiteralPath $environment -PathType Leaf)) {
    throw '找不到 prepare 创建的隔离项目清单和配置。'
}
if ((Get-Content -LiteralPath $manifest -Raw | ConvertFrom-Json).project -ne $Project) {
    throw '隔离项目清单与参数不一致。'
}

switch ($Action) {
    config { Invoke-Compose @('config','--quiet') }
    up {
        Invoke-Compose @('up','-d','--build','--wait','--wait-timeout','240')
        Invoke-Compose @('build','acceptance')
    }
    test {
        Archive-TestEvidence
        Invoke-Compose @('run','--rm','--no-deps','acceptance')
    }
    status { Invoke-Compose @('ps','-a') }
    reset {
        # 只清理 prepare 记录的随机独占项目及其卷。
        Invoke-Compose @('down','--volumes')
        Invoke-Compose @('up','-d','--wait','--wait-timeout','240')
    }
    down { Invoke-Compose @('down') }
}
