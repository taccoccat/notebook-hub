"""Tool Executor — 도구 실행을 권한 확인 → timeout → retry → 감사 기록으로 감싼다.

LLM이 요청한 도구 호출은 신뢰할 수 없는 입력이다. 실행 실패를 예외로 터뜨리지 않고
is_error=True인 ToolResult로 돌려주는 이유: 오류 내용을 tool_result로 LLM에게
되돌려주면 Agent가 스스로 교정(다른 인자로 재시도, 다른 도구 선택)할 수 있다.
"""

from __future__ import annotations

import time
from concurrent.futures import ThreadPoolExecutor
from concurrent.futures import TimeoutError as FutureTimeoutError
from dataclasses import dataclass
from typing import Any

from ops_agent.harness.audit import AuditLog
from ops_agent.harness.permission import PermissionLayer
from ops_agent.harness.registry import ToolRegistry, UnknownToolError


class TransientToolError(Exception):
    """일시적 실패(네트워크 순단 등) — 재시도 대상. 도구 구현이 명시적으로 던진다."""


@dataclass(frozen=True)
class ToolResult:
    content: str
    is_error: bool = False
    # 사람이 거부한 경우 True — W6 Loop의 종료 조건 3(위험 도구 거부) 판단에 쓴다
    denied: bool = False


class ToolExecutor:
    def __init__(
        self,
        registry: ToolRegistry,
        permission_layer: PermissionLayer,
        audit: AuditLog,
        *,
        timeout_seconds: float = 10.0,
        max_retries: int = 2,
        retry_backoff_seconds: float = 0.5,
    ) -> None:
        self._registry = registry
        self._permission = permission_layer
        self._audit = audit
        self._timeout = timeout_seconds
        self._max_retries = max_retries
        self._backoff = retry_backoff_seconds

    def execute(self, name: str, tool_input: dict[str, Any]) -> ToolResult:
        started = time.monotonic()
        try:
            spec = self._registry.get(name)
        except UnknownToolError as e:
            result = ToolResult(content=str(e), is_error=True)
            self._log(name, tool_input, "unknown_tool", started, retries=0)
            return result

        decision = self._permission.check(spec.permission, name, tool_input)
        self._audit.log(
            "permission_decision",
            tool=name,
            permission=decision.permission.value,
            allowed=decision.allowed,
            reason=decision.reason,
        )
        if not decision.allowed:
            self._log(name, tool_input, "denied", started, retries=0)
            return ToolResult(
                content=f"사용자가 {name} 실행을 거부했습니다.", is_error=True, denied=True
            )

        retries = 0
        while True:
            try:
                content = self._run_with_timeout(spec.handler, tool_input)
                self._log(name, tool_input, "ok", started, retries=retries)
                return ToolResult(content=content)
            except FutureTimeoutError:
                # timeout은 재시도하지 않는다 — 같은 호출은 또 걸릴 가능성이 높다
                self._log(name, tool_input, "timeout", started, retries=retries)
                return ToolResult(
                    content=f"{name} 실행이 {self._timeout}초를 초과해 중단되었습니다.",
                    is_error=True,
                )
            except TransientToolError as e:
                if retries >= self._max_retries:
                    self._log(name, tool_input, "error", started, retries=retries)
                    return ToolResult(content=f"{name} 일시 오류(재시도 소진): {e}", is_error=True)
                retries += 1
                time.sleep(self._backoff * retries)
            except Exception as e:  # noqa: BLE001 — 오류를 LLM에 되돌려주기 위한 의도적 캐치
                self._log(name, tool_input, "error", started, retries=retries)
                return ToolResult(
                    content=f"{name} 실행 오류: {type(e).__name__}: {e}", is_error=True
                )

    def _run_with_timeout(self, handler: Any, tool_input: dict[str, Any]) -> str:
        # 도구는 동기 함수이므로 스레드에 태워 timeout을 강제한다.
        # (timeout 시 스레드 자체는 중단되지 않지만, 결과 대기는 끊는다 — 알려진 한계)
        with ThreadPoolExecutor(max_workers=1) as pool:
            future = pool.submit(handler, tool_input)
            return future.result(timeout=self._timeout)

    def _log(
        self, name: str, tool_input: dict[str, Any], outcome: str, started: float, *, retries: int
    ) -> None:
        self._audit.log(
            "tool_call",
            tool=name,
            input=tool_input,
            outcome=outcome,
            retries=retries,
            duration_ms=round((time.monotonic() - started) * 1000, 1),
        )
