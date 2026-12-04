"""统一 ASP_ 配置入口；本地执行日志与配额使用同一 SQLite 文件。"""
from pathlib import Path

from pydantic import Field
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_prefix="ASP_COLLECTOR_", extra="forbid")

    db_path: Path = Path("build/collector/execution.sqlite3")
    snapshot_dir: Path = Path("build/collector/synthetic-snapshots")
    registry_path: Path = Path("data-plane/config/synthetic-sources.json")
    max_retries: int = Field(default=3, ge=0)
    timeout_seconds: float = Field(default=1800, gt=0, allow_inf_nan=False)
