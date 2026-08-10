from __future__ import annotations

from ops_agent.harness import Permission, PermissionLayer


def test_auto_allowed_without_approver_interaction():
    calls: list[str] = []

    def approver(name, tool_input):
        calls.append(name)
        return False

    layer = PermissionLayer(approver=approver)
    decision = layer.check(Permission.AUTO, "read_metric", {"query": "up"})

    assert decision.allowed is True
    assert calls == []  # AUTO는 approver를 부르지 않는다


def test_ask_approved():
    layer = PermissionLayer(approver=lambda n, i: True)
    decision = layer.check(Permission.ASK, "replay_dlq", {"limit": 5})
    assert decision.allowed is True
    assert decision.permission is Permission.ASK


def test_ask_denied():
    layer = PermissionLayer(approver=lambda n, i: False)
    decision = layer.check(Permission.ASK, "replay_dlq", {})
    assert decision.allowed is False
    assert "거부" in decision.reason
