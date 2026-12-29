"""从一次事实库事务发布统计服务的只读全量快照。"""
import argparse
import hashlib
import json
import mmap
import os
from datetime import datetime, timezone
from pathlib import Path
from tempfile import NamedTemporaryFile
from typing import Any

from etl.merge.database import Database, Session


def _iso_utc(value: Any) -> str:
    """把数据库 UTC 时间规范为 ISO-8601；空库回退到当前时刻。"""
    if value is None:
        return datetime.now(timezone.utc).isoformat()
    if hasattr(value, "astimezone"):
        parsed = value
    else:
        parsed = datetime.fromisoformat(str(value).replace(" ", "T"))
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=timezone.utc)
    return parsed.astimezone(timezone.utc).isoformat()


def collect(db: Session, mock: bool) -> dict[str, Any]:
    """只取未删除、未归并且公开的有效成果，署名机构保留逐条关系，模拟与正式分卷。"""
    watermark = db.one("""SELECT MAX(updated_at) AS data_as_of FROM out_output
                          WHERE deleted=0 AND merged_into IS NULL AND is_public=1 AND is_simulated=?""",
                       (int(mock),))
    as_of = _iso_utc(watermark["data_as_of"] if watermark else None)
    outputs: dict[int, dict[str, Any]] = {}
    for row in db.all("""SELECT id, output_type, related_year FROM out_output
                         WHERE deleted=0 AND merged_into IS NULL AND is_public=1 AND is_simulated=?
                         ORDER BY id""", (int(mock),)):
        outputs[row["id"]] = dict(id=row["id"], type=row["output_type"], year=row["related_year"],
                                  simulated=mock, authorships=[], fieldIds=[])
    fields, institutions, claimed = {}, {}, set()
    for row in db.all("""SELECT l.output_id, f.id, f.code FROM out_output_field l
                         JOIN sch_field f ON f.id=l.field_id AND f.taxonomy_version=l.taxonomy_version
                         ORDER BY l.output_id, f.id"""):
        if row["output_id"] in outputs:
            fields[row["id"]] = row["code"]
            outputs[row["output_id"]]["fieldIds"].append(row["id"])
    for row in db.all("""SELECT a.output_id, a.scholar_id, s.display_name, i.id, i.name,
                         EXISTS(SELECT 1 FROM clm_portal_grant g WHERE g.scholar_id=a.scholar_id
                                AND g.revoked_at IS NULL) AS claimed
                         FROM out_output_author a JOIN sch_scholar s ON s.id=a.scholar_id
                         LEFT JOIN out_output_author_institution ai ON ai.author_id=a.id
                         LEFT JOIN sch_institution i ON i.id=ai.institution_id
                         ORDER BY a.output_id, a.author_order, a.id, i.id"""):
        if row["output_id"] not in outputs:
            continue
        if row["claimed"]:
            claimed.add(row["scholar_id"])
        if row["id"] is not None:
            institutions[row["id"]] = row["name"]
        outputs[row["output_id"]]["authorships"].append(dict(
            scholarId=row["scholar_id"], scholarName=row["display_name"], institutionId=row["id"]))
    return dict(outputs=list(outputs.values()), fieldCodes=fields, claimedScholarIds=sorted(claimed),
                institutions=[dict(id=k, name=v) for k, v in institutions.items()],
                mock=mock, dataAsOf=as_of, generatedAt=datetime.now(timezone.utc).isoformat(),
                metricVersion="metric-v1")


def atomic_write(path: Path, content: bytes) -> None:
    """同卷落盘并校验后替换，读端只看见完整文件。"""
    with NamedTemporaryFile(dir=path.parent, delete=False) as stream:
        temp = Path(stream.name)
        stream.write(content)
        stream.flush()
        os.fsync(stream.fileno())
    try:
        if temp.read_bytes() != content:
            raise OSError("统计快照校验失败")
        temp.chmod(0o640)
        temp.replace(path)
    finally:
        temp.unlink(missing_ok=True)


def _same_publication(directory: Path, current: str | None, content: bytes) -> bool:
    """仅忽略本次生成时间。先校验磁盘原件，再用原时间重算候选摘要，避免反序列化两份全量事实。"""
    if not current or len(current) != 64 or any(c not in "0123456789abcdef" for c in current):
        return False
    # 发布器按固定顺序序列化，顶层 generatedAt 位于所有业务字段之后。
    marker = b'"generatedAt": "'
    offset = content.rindex(marker) + len(marker)
    end = content.index(b'"', offset)
    try:
        with (directory / (current + ".json")).open("rb") as stream:
            if os.fstat(stream.fileno()).st_size <= offset:
                return False
            with mmap.mmap(stream.fileno(), 0, access=mmap.ACCESS_READ) as saved:
                if saved[offset - len(marker):offset] != marker or hashlib.sha256(saved).hexdigest() != current:
                    return False
                stop = saved.find(b'"', offset)
                if stop < 0:
                    return False
                candidate = hashlib.sha256(memoryview(content)[:offset])
                candidate.update(saved[offset:stop])
                candidate.update(memoryview(content)[end:])
                return candidate.hexdigest() == current
    except FileNotFoundError:
        return False


def publish(database: Database, directory: Path, mock: bool = False) -> None:
    """单写者按清单发布，刷新期间和失败时保留旧版本引用。"""
    directory.mkdir(parents=True, exist_ok=True)
    manifest = directory / "manifest.json"
    old = json.loads(manifest.read_bytes()) if manifest.exists() else {}
    if old.get("mock", mock) != mock:
        raise ValueError("正式与模拟快照必须使用独立目录")

    def switch(state: str, current: str | None, previous: str | None) -> None:
        atomic_write(manifest, json.dumps(dict(state=state, current=current, previous=previous,
                                               mock=mock)).encode())

    current, previous = old.get("current"), old.get("previous")
    switch("refreshing", current, previous)
    try:
        with database.transaction() as db:
            content = json.dumps(collect(db, mock), ensure_ascii=False).encode()
        if _same_publication(directory, current, content):
            switch("ready", current, previous)
            return
        digest = hashlib.sha256(content).hexdigest()
        atomic_write(directory / (digest + ".json"), content)
        switch("ready", digest, current)
    except Exception:
        switch("refresh_failed", current, previous)
        raise


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    parser.add_argument("--mock", action="store_true")
    args = parser.parse_args()
    publish(Database.from_env(), args.output, args.mock)
