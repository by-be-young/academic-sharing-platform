"""C2-03 四类确定性合成来源；生成带游标的固定页面供原 Worker 采集。"""
import hashlib
import json
from pathlib import Path
from typing import Any

from collector.sources import SourceRegistry

KINDS = ('paper', 'patent', 'project', 'award')
STAMP = '2026-12-17T00:00:00Z'
ATTRIBUTION = 'SCHOLARIS C2-03 原创合成元数据；非真实学术成果'


def write_json(path: Path, value: Any) -> None:
    """同目录原子替换，重启时只读取完整文件。"""
    path.parent.mkdir(parents=True, exist_ok=True)
    temporary = path.with_suffix(path.suffix + '.tmp')
    temporary.write_text(json.dumps(value, ensure_ascii=False, sort_keys=True, indent=2) + '\n', encoding='utf-8')
    temporary.replace(path)


def record(kind: str, number: int, revision: int = 1) -> dict[str, Any]:
    """标题用稳定散列编码生成不同合成主题，保留肉眼和机器标记。"""
    digest = hashlib.sha256(f'C2-03-v1/{kind}/{number}'.encode()).digest()
    topic = ''.join(chr(0x4e00 + int.from_bytes(digest[i:i+2], 'big') % 20000) for i in range(0, 32, 2))
    author = '合成作者甲'
    details = {
        'paper': {'volume': '1', 'issue': '1', 'pages': '1-8', 'citationSource': 'SYNTHETIC'},
        'patent': {'patentType': 'SYNTHETIC', 'applicant': f'SYNTHETIC 合成机构版本{revision}', 'filingDate': '2020-01-01', 'grantDate': '2021-01-01'},
        'project': {'projectNo': f'SYNTHETIC-{number}', 'leaderName': author, 'category': f'SYNTHETIC 版本{revision}', 'startDate': '2020-01-01', 'endDate': '2021-01-01'},
        'award': {'awardName': 'SYNTHETIC 合成奖', 'awardLevel': f'SYNTHETIC 版本{revision}', 'awardingBody': 'SYNTHETIC 合成机构'},
    }[kind]
    return dict(synthetic=True, source_code=f'synthetic-bulk-{kind}', external_id=f'synthetic-{kind}-{number:06}',
                source_version=revision, type=kind, title=f'SYNTHETIC {topic}', date=str(2000 + number % 25),
                authors=[dict(name=author, order=1, affiliation='SYNTHETIC 合成机构', role='author')],
                source_url=f'https://scholaris.invalid/{kind}/{number}', fetched_at=STAMP,
                attribution=ATTRIBUTION, fields=['SYNTHETIC'], details=details, outputStatus='SYNTHETIC',
                abstract=f'SYNTHETIC 合成摘要版本{revision}' if kind == 'paper' else None,
                venue='SYNTHETIC' if kind == 'paper' else None,
                keywords=['SYNTHETIC'] if kind == 'paper' else None,
                citationCount=revision if kind == 'paper' else None)


def prepare(root: Path, per_type: int = 2500, page_size: int = 1000) -> SourceRegistry:
    """配置/页面可重复生成；更改既有工作目录参数必须使用新目录。"""
    if not 1 <= per_type <= 100000 or not 1 <= page_size <= 1000:
        raise ValueError('per_type 为1～100000，page_size 为1～1000（ETL-003 P7）')
    manifest = {'dataset': 'synthetic-c2-03-v1', 'perType': per_type, 'pageSize': page_size}
    manifest_path = root / 'manifest.json'
    if manifest_path.exists() and json.loads(manifest_path.read_text(encoding='utf-8')) != manifest:
        raise ValueError('既有合成目录参数不同，请使用新的 --work-dir')
    write_json(manifest_path, manifest)
    sources = []
    for index, kind in enumerate(KINDS):
        # 独立增量页面只包含第1条的版本2；其余记录不会全量重写。
        pages: dict[str, Any] = {}
        for offset in range(0, per_type, page_size):
            end = min(per_type, offset + page_size)
            pages[f'page-{offset:06}'] = dict(records=[record(kind, i) for i in range(offset + 1, end + 1)],
                checkpoint=f'offset:{end}', failures=['retryable'] if offset == 0 else [])
        path = root / 'input' / f'synthetic-{kind}.json'
        write_json(path, pages)
        write_json(root / 'input' / f'synthetic-{kind}-incremental.json', {
            'revision-2': dict(records=[record(kind, 1, 2)], checkpoint='revision:2', failures=[])
        })
        sources.append(dict(source_id=str(9101 + index), source_name=f'SYNTHETIC C2-03 {kind}', source_type=kind,
            access_method='synthetic', domain='scholaris.invalid', config_version='synthetic-c2-03-v1',
            permission_status='approved', mock_data_ref=path.as_posix(), status='active', robots_allowed=True,
            license='CC0-1.0（原创合成元数据）', attribution=ATTRIBUTION,
            rate_limit=dict(request_interval_seconds=10, concurrency=2), crawl_delay=10, synthetic=True))
    registry = SourceRegistry.model_validate({'sources': sources})
    write_json(root / 'synthetic-sources.json', registry.model_dump(mode='json'))
    return registry
