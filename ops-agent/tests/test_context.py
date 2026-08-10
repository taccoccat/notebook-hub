from __future__ import annotations

from ops_agent.harness import ContextManager


def test_add_messages():
    ctx = ContextManager()
    ctx.add_user("알림: lag 급증")
    ctx.add_assistant("확인하겠습니다")
    assert [m["role"] for m in ctx.messages] == ["user", "assistant"]


def test_usage_accumulates():
    ctx = ContextManager()
    ctx.record_usage(100, 50)
    ctx.record_usage(200, 30)
    assert ctx.total_input_tokens == 300
    assert ctx.total_output_tokens == 80


def test_trim_keeps_first_message_and_pairs():
    """예산 초과 시 최초 alert(user)는 유지하고, 오래된 대화를 쌍 단위로 제거한다."""
    ctx = ContextManager(max_estimated_tokens=200, keep_recent=2)
    ctx.add_user("ALERT: consumer lag > 1000")  # 항상 유지되어야 함

    for i in range(20):
        ctx.add_assistant(f"assistant {i} " + "x" * 100)
        ctx.add_user(f"tool_result {i} " + "y" * 100)

    assert ctx.messages[0]["content"] == "ALERT: consumer lag > 1000"
    assert ctx.estimated_tokens() <= 200 or len(ctx.messages) <= 3
    # 쌍 단위 제거라 role 교대가 유지된다 (첫 user 다음은 assistant)
    assert ctx.messages[1]["role"] == "assistant"


def test_no_trim_under_budget():
    ctx = ContextManager(max_estimated_tokens=100_000)
    for i in range(10):
        ctx.add_user(f"메시지 {i}")
    assert len(ctx.messages) == 10
