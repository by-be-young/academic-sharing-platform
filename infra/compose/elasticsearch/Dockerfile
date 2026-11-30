# Elasticsearch 8.15.3 + IK 中文分词 + 拼音分析插件
# 插件包与 ES 版本一一对应，随构建上下文归档，避免构建时依赖外网下载。
# 升级 ES 时同步替换 plugins/ 下的两个 zip，并核对版本号。
FROM elasticsearch:8.15.3

USER root
COPY elasticsearch-analysis-ik-8.15.3.zip /tmp/
COPY elasticsearch-analysis-pinyin-8.15.3.zip /tmp/
RUN bin/elasticsearch-plugin install --batch file:///tmp/elasticsearch-analysis-ik-8.15.3.zip \
 && bin/elasticsearch-plugin install --batch file:///tmp/elasticsearch-analysis-pinyin-8.15.3.zip \
 && mkdir -p config/analysis \
 && rm -f /tmp/elasticsearch-analysis-*.zip
USER elasticsearch
