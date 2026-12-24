"""仓库根 python -m etl.incremental run/report；工作目录明确标识 synthetic。"""
import argparse
import json
from pathlib import Path

from etl.incremental.pipeline import run
from etl.incremental.report import report


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('action', choices=['run', 'report', 'index'])
    parser.add_argument('--work-dir', type=Path, default=Path('build/c2-03-synthetic'))
    parser.add_argument('--per-type', type=int, default=2500)
    parser.add_argument('--page-size', type=int, default=1000)
    parser.add_argument('--es-url', default='http://127.0.0.1:9200')
    parser.add_argument('--index-version', type=int, default=1)
    args = parser.parse_args()
    if args.work_dir.is_absolute() or '..' in args.work_dir.parts or 'synthetic' not in args.work_dir.name:
        parser.error('--work-dir 必须为仓库内含 synthetic 标记的相对目录')
    if args.action == 'index':
        from etl.incremental.real_es import project
        result = project(args.work_dir, args.es_url, args.index_version)
    else:
        result = run(args.work_dir, per_type=args.per_type, page_size=args.page_size) if args.action == 'run' else report(args.work_dir)
    print(json.dumps(result, ensure_ascii=False, indent=2))


if __name__ == '__main__':
    main()
