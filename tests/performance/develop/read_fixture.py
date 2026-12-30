"""临时读取现有公开 ES 索引。入口绑定回环，使用测试证书和独立 Redis。"""
import json
from pathlib import Path
import secrets
import subprocess
import sys

root = Path(__file__).resolve().parent
jar, = root.glob('search-service-*.jar')
network = "scholaris_default"
services = {
    "devredis": dict(image="docker.1panel.live/library/redis:7.4-alpine"),
    "perfsearch": dict(image="scholaris-search:latest", volumes=[f"{jar}:/app/app.jar:ro"],
                       networks=["default", "index"],
                       environment=dict(ASP_SEARCH_BIND="0.0.0.0", ASP_ES_ENDPOINT="http://scholaris-es-1:9200",
                                        ASP_REDIS_HOST="devredis", JAVA_TOOL_OPTIONS="-Xmx512m",
                                        ASP_SEARCH_CURSOR_KEY=secrets.token_hex(32))),
    "gateway": dict(image="scholaris-gateway:latest", environment=dict(
        ASP_GATEWAY_BIND="0.0.0.0", ASP_SEARCH_URL="http://perfsearch:8083",
        ASP_AUTH_JWT_SECRET=secrets.token_hex(32), ASP_SERVICE_TOKEN=secrets.token_hex(32))),
    "web": dict(image="scholaris-web:latest", depends_on=["gateway"], ports=["127.0.0.1:18963:443"],
                volumes=[f"{root}/nginx.conf:/etc/nginx/conf.d/default.conf:ro",
                         f"{root}/certs:/etc/nginx/certs:ro"],
                logging=dict(driver="local", options={"max-size":"150m","max-file":"2"})),
}
config = dict(services=services,networks={"index":dict(external=True,name=network)})
mode = sys.argv[1]
args = {"up":["up","-d","--pull","never"],"down":["down","-v","--timeout","5"]}[mode]
subprocess.run(["docker","compose","-p",root.name,"-f","-",*args],input=json.dumps(config),text=True,check=True)
