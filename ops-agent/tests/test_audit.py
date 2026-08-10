from __future__ import annotations

import json

from ops_agent.harness import AuditLog


def test_jsonl_append_and_parse(tmp_path):
    audit = AuditLog(tmp_path / "a.jsonl", session_id="s1")
    audit.log("tool_call", tool="read_metric", outcome="ok")
    audit.log("loop_end", reason="end_turn")

    lines = (tmp_path / "a.jsonl").read_text(encoding="utf-8").splitlines()
    assert len(lines) == 2

    first = json.loads(lines[0])
    assert first["session_id"] == "s1"
    assert first["type"] == "tool_call"
    assert first["tool"] == "read_metric"
    assert "ts" in first


def test_creates_parent_dirs(tmp_path):
    audit = AuditLog(tmp_path / "nested" / "dir" / "a.jsonl", session_id="s1")
    audit.log("event")
    assert audit.path.exists()


def test_korean_not_escaped(tmp_path):
    """ensure_ascii=False — 감사 로그를 사람이 직접 읽을 수 있어야 한다."""
    audit = AuditLog(tmp_path / "a.jsonl", session_id="s1")
    audit.log("permission_decision", reason="사용자가 거부")
    raw = (tmp_path / "a.jsonl").read_text(encoding="utf-8")
    assert "사용자가 거부" in raw
