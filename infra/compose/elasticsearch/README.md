# Elasticsearch 8.15.3 本地镜像

`Dockerfile` 基于 `elasticsearch:8.15.3`，安装 `analysis-ik` 与 `analysis-pinyin` 两个插件。插件包随构建上下文归档，构建时不依赖外网下载。

| 文件 | 来源 | SHA-256 |
| --- | --- | --- |
| `elasticsearch-analysis-ik-8.15.3.zip` | `https://release.infinilabs.com/analysis-ik/stable/elasticsearch-analysis-ik-8.15.3.zip` | `93D5FE19901E6002BA112F4EAF223B608F07550D7E084F3CD8274F43BAA5E466` |
| `elasticsearch-analysis-pinyin-8.15.3.zip` | `https://release.infinilabs.com/analysis-pinyin/stable/elasticsearch-analysis-pinyin-8.15.3.zip` | `DEB14FC44F879F97782EF89E817E38FAE485960612F7DCD13B9A21D76177EEED` |

## 升级步骤

1. 把 `Dockerfile` 的 `FROM elasticsearch:<版本>` 改为目标版本；
2. 从 InfiniLabs 下载同版本的 IK 与 Pinyin zip，替换本目录两个文件；
3. 更新上表来源与 SHA-256；
4. 重建镜像并启动：`docker compose -f infra/compose/docker-compose.dev.yml --env-file .env up -d --build elasticsearch`；
5. 执行 `GET /_cat/plugins?v`，确认两个插件版本与 ES 一致；再写入三份索引模板并创建 `asp_*_v1` 索引。

## 当前验证

2026-11-30 本地构建成功，`_cat/plugins` 返回 `analysis-ik 8.15.3` 与 `analysis-pinyin 8.15.3`；三份模板、三个物理索引、三个读别名与 IK/Pinyin/同义词分析均通过。详见 `docs/07-部署与运维/部署验证记录.md`。
