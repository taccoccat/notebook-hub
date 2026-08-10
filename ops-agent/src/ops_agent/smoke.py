"""로컬 인프라 대상 스모크 체크 — `uv run python -m ops_agent.smoke`.

LLM 없이 하네스 배선(레지스트리 → 권한 → 실행기 → 감사 로그)만 실제 인프라에
돌려본다. docker compose 스택이 떠 있어야 의미 있는 결과가 나온다.
"""

from __future__ import annotations

import uuid

from ops_agent.config import Settings
from ops_agent.harness import AuditLog, PermissionLayer, ToolExecutor
from ops_agent.tools import build_registry

CHECKS: list[tuple[str, dict]] = [
    ("read_metric", {"query": "up"}),
    ("query_log", {"service": "note-api", "minutes": 30, "limit": 5}),
    ("get_consumer_lag", {}),
    ("list_dlq_messages", {"limit": 5}),
    ("explain_query", {"sql": "SELECT count(*) FROM notes"}),
]


def main() -> None:
    settings = Settings()
    session_id = f"smoke-{uuid.uuid4().hex[:8]}"
    audit = AuditLog(settings.audit_dir / f"{session_id}.jsonl", session_id)
    executor = ToolExecutor(
        build_registry(settings), PermissionLayer(), audit, timeout_seconds=15.0
    )

    for name, tool_input in CHECKS:
        print(f"\n=== {name}({tool_input}) ===")
        result = executor.execute(name, tool_input)
        marker = "❌" if result.is_error else "✅"
        print(f"{marker} {result.content}")

    print(f"\n감사 로그: {audit.path}")


if __name__ == "__main__":
    main()
