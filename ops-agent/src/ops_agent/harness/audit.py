"""Audit Log — Agent의 모든 결정·도구 호출을 JSON Lines 파일로 기록한다.

"Agent가 왜 그런 판단을 했는가"를 사후에 재구성할 수 있어야 운영 도구로 신뢰할 수
있다. 한 줄 = 한 이벤트인 JSONL을 쓰는 이유: append-only라 쓰기가 싸고, 장애로
중간에 끊겨도 이전 줄들은 온전하며, jq/grep으로 바로 분석 가능.
"""

from __future__ import annotations

import json
from datetime import UTC, datetime
from pathlib import Path
from typing import Any


class AuditLog:
    def __init__(self, path: Path, session_id: str) -> None:
        self._path = path
        self._session_id = session_id
        path.parent.mkdir(parents=True, exist_ok=True)

    @property
    def path(self) -> Path:
        return self._path

    def log(self, event_type: str, **payload: Any) -> None:
        record = {
            "ts": datetime.now(UTC).isoformat(),
            "session_id": self._session_id,
            "type": event_type,
            **payload,
        }
        # 매번 열고 닫는다 — 이벤트 빈도가 낮아 오버헤드보다 유실 방지가 중요
        with self._path.open("a", encoding="utf-8") as f:
            f.write(json.dumps(record, ensure_ascii=False, default=str) + "\n")

    def log_llm_call(self, *, model: str, stop_reason: str | None, usage: Any) -> None:
        self.log(
            "llm_call",
            model=model,
            stop_reason=stop_reason,
            input_tokens=getattr(usage, "input_tokens", None),
            output_tokens=getattr(usage, "output_tokens", None),
        )
