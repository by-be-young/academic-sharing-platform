"""只供 C2-03 隔离夹具：登记来源/词典，并公开明确标记的模拟事实。"""
from collector.sources import SourceRegistry, validate_source
from etl.merge.database import Database
from etl.models import SourceSpec


def register_demo_source(database: Database, source: SourceSpec) -> None:
    """四类演示样本的来源登记也收口在 merge，不从命令行入口直接写表。"""
    if database.mysql:
        raise ValueError("演示样本仅允许隔离 SQLite")
    database.initialize_fixture()
    with database.transaction() as db:
        if not db.one("SELECT id FROM col_source WHERE id=?", (source.source_id,)):
            db.execute("INSERT INTO col_source (id,name) VALUES (?,?)", (source.source_id, source.source_code))


def register(database: Database, registry: SourceRegistry) -> dict[str, SourceSpec]:
    if database.mysql:
        raise ValueError('合成验收只允许显式隔离 SQLite，禁止写正式 MySQL')
    database.initialize_fixture()
    specs = {}
    with database.transaction() as db:
        for source in registry.sources:
            admission = validate_source(source)
            if not admission.eligible or not source.attribution:
                raise ValueError('合成来源缺少准入登记或 attribution')
            sid = int(source.source_id)
            previous = db.one('SELECT * FROM col_source WHERE id=?', (sid,))
            if previous is None:
                db.execute('INSERT INTO col_source (id,name,robots_allowed,license,rate_limit,config_version,status,permission_status,attribution) VALUES (?,?,?,?,?,?,?,?,?)',
                    (sid, source.source_name, 1, source.license, 1/admission.interval, source.config_version, source.status, source.permission_status, source.attribution))
            elif (previous['config_version'], previous['license'], previous['attribution']) != (source.config_version, source.license, source.attribution):
                raise ValueError('来源登记版本或许可冲突')
            specs[source.source_id] = SourceSpec(source_id=sid, source_code=f'synthetic-bulk-{source.source_type}',
                robots_allowed=True, license=source.license, rate_limit=1/admission.interval, approved=True, synthetic=True,
                taxonomy_version='synthetic-c2-03-v1', institution_aliases={'synthetic合成机构': [9199]},
                field_mapping={'SYNTHETIC': 'SYNTHETIC'}, field_keywords={})
        if db.one('SELECT id FROM sch_institution WHERE id=9199') is None:
            db.execute("INSERT INTO sch_institution (id,name,name_norm) VALUES (9199,'SYNTHETIC 合成机构','synthetic合成机构')")
        if db.one('SELECT id FROM sch_field WHERE id=9199') is None:
            db.execute("INSERT INTO sch_field (id,code,taxonomy_version) VALUES (9199,'SYNTHETIC','synthetic-c2-03-v1')")
    return specs


def publish_simulated(database: Database) -> None:
    """公开测试夹具只在隔离库生效；事实内容和 Outbox 始终由 Merger 产生。"""
    if database.mysql:
        raise ValueError('禁止向正式 MySQL 发布合成事实')
    with database.transaction() as db:
        if db.one('SELECT id FROM out_output WHERE is_simulated<>1'):
            raise ValueError('隔离库含非合成事实')
        db.execute('UPDATE out_output SET is_public=1 WHERE is_simulated=1 AND is_public=0')
