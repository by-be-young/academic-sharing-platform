# 在独立进程 pwsh -File 中执行，只使用本次创建的空容器。
$ErrorActionPreference = 'Stop'
Set-Location (Resolve-Path (Join-Path $PSScriptRoot '../..'))
$env:PYTHONPATH = "$PWD/data-plane" + [IO.Path]::PathSeparator + $env:PYTHONPATH
$env:PATH = "$env:JAVA_HOME/bin" + [IO.Path]::PathSeparator + $env:PATH
$env:ASP_SEARCH_TEST_ES = 'http://127.0.0.1:19222'
$env:ASP_ETL_NATIVE_MYSQL = '1'
$env:ASP_C211_RECOVERY = '1'
$env:ASP_SEARCH_TEST_RABBIT = '1'
$env:ASP_ETL_MQ_HOST = '127.0.0.1'
$env:ASP_ETL_MQ_PORT = '15682'
$env:ASP_ETL_MQ_USER = 'c211'
$env:ASP_ETL_MQ_PASSWORD = [guid]::NewGuid().ToString('N')
$env:RABBITMQ_DEFAULT_USER = $env:ASP_ETL_MQ_USER
$env:RABBITMQ_DEFAULT_PASS = $env:ASP_ETL_MQ_PASSWORD
$env:ASP_ETL_MQ_VHOST = '/'
$env:ASP_ETL_MQ_EXCHANGE = 'c211.recovery'

# 两组各使用全新的 ES 索引空间，独占队列在连接关闭时删除。
$mq = docker run --rm -d -p 127.0.0.1:15682:5672 -e RABBITMQ_DEFAULT_USER -e RABBITMQ_DEFAULT_PASS rabbitmq:4.1-management-alpine
if ($LASTEXITCODE) { throw 'RabbitMQ 启动失败' }
try {
    foreach ($case in 'recovery','search') {
        $es = docker run --rm -d -p 127.0.0.1:19222:9200 -e 'discovery.type=single-node' -e 'xpack.security.enabled=false' -e 'ES_JAVA_OPTS=-Xms512m -Xmx512m' -v "${PWD}/data/seeds/synonyms.txt:/usr/share/elasticsearch/config/analysis/synonyms.txt:ro" scholaris-a2-es:latest
        if ($LASTEXITCODE) { throw 'ES 启动失败' }
        try {
            for ($i=0; $i -lt 90; $i++) {
                try {
                    $health = Invoke-RestMethod "$env:ASP_SEARCH_TEST_ES/_cluster/health?wait_for_status=yellow&timeout=3s" -TimeoutSec 5
                    if (!$health.timed_out -and $health.status -in 'green','yellow') { break }
                    Start-Sleep 1
                }
                catch { Start-Sleep 1 }
            }
            if ($i -eq 90) { throw 'ES 就绪超时' }
            if ($case -eq 'recovery') {
                docker exec $mq rabbitmqctl await_startup --timeout 90
                if ($LASTEXITCODE) { throw 'RabbitMQ 就绪超时' }
                python -m pytest tests/etl/test_c211_recovery.py tests/etl/test_mysql.py -q -s
            } else {
                # 上一轮的自动删除交换机已随独占队列销毁。为真实消费者声明固定交换机。
                python -c "import os; from etl.merge.outbox import RabbitTransport; t=RabbitTransport(); t.channel.exchange_declare(os.environ['ASP_ETL_MQ_EXCHANGE'],exchange_type='direct'); t.close()"
                if ($LASTEXITCODE) { throw '声明交换机失败' }
                python -m pytest tests/etl/test_output_search_live.py -q -s
                if ($LASTEXITCODE) { throw '搜索联测失败' }
                # 复用检索用例已发布的合成文档，按门户 HTTP 夹具的授权学者编号另建一条。
                $env:ASP_ES_ENDPOINT = $env:ASP_SEARCH_TEST_ES
                $env:ASP_ES_USER = ''
                $env:ASP_ES_PASSWORD = ''
                $env:ASP_C211_PORTAL = '1'
                $document = (Invoke-RestMethod "$env:ASP_ES_ENDPOINT/asp_outputs/_doc/101")._source
                $document.output_id = '211'
                foreach ($author in $document.authors) { $author.scholar_id = '10' }
                Invoke-RestMethod "$env:ASP_ES_ENDPOINT/asp_outputs_v1/_doc/211?refresh=true" -Method Put -ContentType 'application/json' -Body (ConvertTo-Json $document -Depth 12) | Out-Null
                Push-Location services
                try {
                    .\mvnw.cmd -B -ntp -pl scholar-service -am '-Dtest=PortalWriteHttpTest#repeatsPortalReadsWithoutChangingFacts' '-Dsurefire.failIfNoSpecifiedTests=false' test
                } finally { Pop-Location }
            }
            if ($LASTEXITCODE) { throw "回归失败 $case" }
        } finally { docker stop $es | Out-Null }
    }
} finally { docker stop $mq | Out-Null }
