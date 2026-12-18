"""可选真实 ES 验证：使用 run 已生成的合成事实，不创建共享/正式数据。"""
import os
from pathlib import Path

import pytest

from etl.incremental.real_es import project


def test_real_es_projection_and_outbox_replay():
    endpoint = os.environ.get('ASP_C203_TEST_ES')
    if not endpoint:
        pytest.skip('需 ASP_C203_TEST_ES 指向独立 ES 8.15.3 + IK/Pinyin/同义词')
    root = Path(os.environ.get('ASP_C203_TEST_WORK_DIR', 'build/c2-03-synthetic'))
    result = project(root, endpoint, 1)
    assert result['total'] >= 10000
    assert result['verified'] is True
    assert project(root, endpoint, 1) == result
