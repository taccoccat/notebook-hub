from __future__ import annotations

import json
import time

from ops_agent.harness import Permission, PermissionLayer, ToolExecutor, ToolRegistry, ToolSpec
from ops_agent.harness.executor import TransientToolError


def _registry_with(handler, permission: Permission = Permission.AUTO) -> ToolRegistry:
    registry = ToolRegistry()
    registry.register(
        ToolSpec(
            name="t",
            description="테스트",
            input_schema={"type": "object"},
            permission=permission,
            handler=handler,
        )
    )
    return registry


def _executor(registry, audit, **kwargs) -> ToolExecutor:
    return ToolExecutor(registry, PermissionLayer(approver=lambda n, i: False), audit, **kwargs)


def test_success(audit):
    executor = _executor(_registry_with(lambda i: "ok"), audit)
    result = executor.execute("t", {})
    assert result.content == "ok"
    assert result.is_error is False


def test_unknown_tool_returns_error_result(audit):
    """존재하지 않는 도구 호출은 예외가 아니라 is_error 결과 — LLM이 스스로 교정하게."""
    executor = _executor(_registry_with(lambda i: "ok"), audit)
    result = executor.execute("ghost", {})
    assert result.is_error is True


def test_handler_exception_becomes_error_result(audit):
    def boom(i):
        raise ValueError("잘못된 인자")

    executor = _executor(_registry_with(boom), audit)
    result = executor.execute("t", {})
    assert result.is_error is True
    assert "ValueError" in result.content


def test_timeout_not_retried(audit):
    calls = []

    def slow(i):
        calls.append(1)
        time.sleep(1.0)
        return "늦음"

    executor = _executor(_registry_with(slow), audit, timeout_seconds=0.1)
    result = executor.execute("t", {})
    assert result.is_error is True
    assert len(calls) == 1  # timeout은 재시도 금지


def test_transient_error_retried_then_succeeds(audit):
    attempts = []

    def flaky(i):
        attempts.append(1)
        if len(attempts) < 3:
            raise TransientToolError("순단")
        return "복구됨"

    executor = _executor(
        _registry_with(flaky), audit, max_retries=2, retry_backoff_seconds=0.01
    )
    result = executor.execute("t", {})
    assert result.content == "복구됨"
    assert len(attempts) == 3


def test_transient_error_exhausts_retries(audit):
    def always_fail(i):
        raise TransientToolError("계속 실패")

    executor = _executor(
        _registry_with(always_fail), audit, max_retries=1, retry_backoff_seconds=0.01
    )
    result = executor.execute("t", {})
    assert result.is_error is True
    assert "재시도 소진" in result.content


def test_ask_denied_sets_denied_flag(audit):
    """거부는 denied=True — W6 Loop가 이 플래그로 종료 조건 3을 판단한다."""
    executor = _executor(_registry_with(lambda i: "ok", Permission.ASK), audit)
    result = executor.execute("t", {})
    assert result.is_error is True
    assert result.denied is True


def test_audit_records_written(audit):
    executor = _executor(_registry_with(lambda i: "ok"), audit)
    executor.execute("t", {"a": 1})

    lines = [json.loads(line) for line in audit.path.read_text().splitlines()]
    types = [r["type"] for r in lines]
    assert "permission_decision" in types
    assert "tool_call" in types
    tool_call = next(r for r in lines if r["type"] == "tool_call")
    assert tool_call["outcome"] == "ok"
    assert tool_call["input"] == {"a": 1}
