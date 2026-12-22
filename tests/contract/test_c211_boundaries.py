"""复核代码中的数据面写边界及部署配置引用。只读仓库文件，不读取环境值。"""
import ast
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BUSINESS_WRITE = re.compile(
    r"\b(?:insert(?:\s+ignore)?\s+into|replace\s+into|update|delete\s+from)\s+[\x60\"]?"
    r"(?:out|sch|clm|evt|gov|col|sys|sta|aud)_", re.I)


def test_data_plane_business_writes_only_in_merge():
    """包含多行 SQL、f-string 的静态片段；采集执行库和本地索引不是业务表。"""
    plane = ROOT / "data-plane"
    violations = []
    for path in plane.rglob("*.py"):
        parts = path.relative_to(plane).parts
        if parts[0] == "build" or parts[:2] == ("etl", "merge") or any(p.startswith(".") for p in parts):
            continue
        for node in ast.walk(ast.parse(path.read_text(encoding="utf-8-sig"))):
            if isinstance(node, ast.Constant) and isinstance(node.value, str) and BUSINESS_WRITE.search(node.value):
                violations.append((path.relative_to(ROOT), node.lineno))
    assert not violations
    assert BUSINESS_WRITE.search("UPDATE\nout_output SET title=?")
    assert BUSINESS_WRITE.search("INSERT INTO col_source VALUES (?)")


def test_service_passwords_use_deployment_config():
    """检查服务资源和二阶段编排中敏感配置的来源，异常只报告位置。"""
    files = list((ROOT / "services").glob("*/src/main/resources/application.yml"))
    files.append(ROOT / "infra/compose/stage2/compose.yaml")
    keys = re.compile(r"^\s*[\w-]*(?:password|secret|private-key|cursor-key|private_key|cursor_key)\s*:", re.I)
    violations = []
    checked = 0
    for path in files:
        for number, line in enumerate(path.read_text(encoding="utf-8").splitlines(), 1):
            match = keys.match(line)
            if match:
                checked += 1
                if not re.match(r"""^\s*["']?\$\{ASP_[A-Z0-9_]+(?:\}|:)""", line[match.end():]):
                    violations.append((path.relative_to(ROOT), number))
    assert checked > 0
    assert not violations
