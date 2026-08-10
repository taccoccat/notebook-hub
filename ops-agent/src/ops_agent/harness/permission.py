"""Permission Layer — 도구별 auto/ask 권한 분기.

Read-only 도구는 auto(자동 허용), 시스템 상태를 바꾸는 도구는 ask(사람 승인 필요).
승인 방법(approver)은 주입 가능해서 CLI 프롬프트/테스트 mock을 바꿔 끼울 수 있다.
사람의 거부는 W6 Loop의 종료 조건 중 하나이므로, 단순 bool이 아니라
Decision으로 이유까지 돌려준다.
"""

from __future__ import annotations

from collections.abc import Callable
from dataclasses import dataclass
from enum import StrEnum
from typing import Any


class Permission(StrEnum):
    AUTO = "auto"
    ASK = "ask"


# (도구 이름, 도구 입력) -> 승인 여부
Approver = Callable[[str, dict[str, Any]], bool]


@dataclass(frozen=True)
class PermissionDecision:
    allowed: bool
    permission: Permission
    reason: str


def cli_approver(tool_name: str, tool_input: dict[str, Any]) -> bool:
    """기본 approver — 터미널에서 y/N 입력을 받는다."""
    print(f"\n⚠️  Agent가 위험 도구 실행을 요청했습니다: {tool_name}")
    print(f"   입력: {tool_input}")
    answer = input("   허용하시겠습니까? [y/N] ").strip().lower()
    return answer in ("y", "yes")


class PermissionLayer:
    def __init__(self, approver: Approver | None = None) -> None:
        self._approver = approver or cli_approver

    def check(
        self, permission: Permission, tool_name: str, tool_input: dict[str, Any]
    ) -> PermissionDecision:
        if permission is Permission.AUTO:
            return PermissionDecision(True, permission, "read-only 도구 — 자동 허용")
        if self._approver(tool_name, tool_input):
            return PermissionDecision(True, permission, "사용자가 승인")
        return PermissionDecision(False, permission, "사용자가 거부")
