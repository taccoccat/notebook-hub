"""Tool Registry — Agent가 호출할 수 있는 도구의 명세(JSON Schema)와 구현을 한곳에 모은다.

LLM에게는 to_api_tools()로 명세만 노출하고, 실제 실행은 ToolExecutor가
여기 등록된 handler를 찾아서 수행한다. 명세와 구현을 분리하는 이유:
- LLM 요청 페이로드에 구현 세부가 섞이지 않게 (명세만 직렬화)
- 권한(permission)을 도구 정의 시점에 강제 (빠뜨릴 수 없게)
"""

from __future__ import annotations

from collections.abc import Callable
from dataclasses import dataclass, field
from typing import Any

from ops_agent.harness.permission import Permission

# 도구 구현 시그니처: 검증된 input dict를 받아 LLM에게 돌려줄 문자열을 반환
ToolHandler = Callable[[dict[str, Any]], str]


class DuplicateToolError(Exception):
    """같은 이름의 도구를 두 번 등록하려 할 때."""


class UnknownToolError(Exception):
    """등록되지 않은 도구를 조회할 때."""


@dataclass(frozen=True)
class ToolSpec:
    name: str
    description: str
    input_schema: dict[str, Any]
    permission: Permission
    handler: ToolHandler = field(repr=False)


class ToolRegistry:
    def __init__(self) -> None:
        self._tools: dict[str, ToolSpec] = {}

    def register(self, spec: ToolSpec) -> None:
        if spec.name in self._tools:
            raise DuplicateToolError(f"이미 등록된 도구: {spec.name}")
        self._tools[spec.name] = spec

    def get(self, name: str) -> ToolSpec:
        try:
            return self._tools[name]
        except KeyError:
            raise UnknownToolError(f"등록되지 않은 도구: {name}") from None

    def names(self) -> list[str]:
        return list(self._tools)

    def to_api_tools(self) -> list[dict[str, Any]]:
        """Messages API의 tools 파라미터 형식으로 변환 (handler/permission은 제외)."""
        return [
            {
                "name": spec.name,
                "description": spec.description,
                "input_schema": spec.input_schema,
            }
            for spec in self._tools.values()
        ]
