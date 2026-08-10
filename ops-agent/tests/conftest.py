from __future__ import annotations

import pytest

from ops_agent.harness import AuditLog


@pytest.fixture
def audit(tmp_path):
    return AuditLog(tmp_path / "audit.jsonl", session_id="test-session")
