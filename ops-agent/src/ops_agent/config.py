"""환경변수 기반 설정.

로컬 개발 기준 기본값은 docker-compose(../docker/docker-compose.yml)의 포트와 일치한다.
"""

from __future__ import annotations

import os
from dataclasses import dataclass, field
from pathlib import Path


@dataclass(frozen=True)
class Settings:
    prometheus_url: str = field(
        default_factory=lambda: os.getenv("OPS_PROMETHEUS_URL", "http://localhost:9090")
    )
    loki_url: str = field(
        default_factory=lambda: os.getenv("OPS_LOKI_URL", "http://localhost:3100")
    )
    kafka_bootstrap: str = field(
        default_factory=lambda: os.getenv("OPS_KAFKA_BOOTSTRAP", "localhost:9092")
    )
    postgres_dsn: str = field(
        default_factory=lambda: os.getenv(
            "OPS_POSTGRES_DSN", "postgresql://notebook:notebook@localhost:5432/notebook"
        )
    )
    dlq_topic: str = field(
        default_factory=lambda: os.getenv("OPS_DLQ_TOPIC", "note.events.dlq")
    )
    consumer_group: str = field(
        default_factory=lambda: os.getenv("OPS_CONSUMER_GROUP", "enrich-worker")
    )
    # 설계서(4.3) 기준 모델. API 키는 anthropic SDK가 ANTHROPIC_API_KEY 환경변수에서 읽는다.
    model: str = field(
        default_factory=lambda: os.getenv("OPS_AGENT_MODEL", "claude-sonnet-4-6")
    )
    audit_dir: Path = field(
        default_factory=lambda: Path(os.getenv("OPS_AUDIT_DIR", "logs"))
    )
