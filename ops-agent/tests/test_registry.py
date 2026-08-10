from __future__ import annotations

import pytest

from ops_agent.harness import Permission, ToolRegistry, ToolSpec
from ops_agent.harness.registry import DuplicateToolError, UnknownToolError


def _spec(name: str = "echo") -> ToolSpec:
    return ToolSpec(
        name=name,
        description="테스트 도구",
        input_schema={"type": "object", "properties": {"msg": {"type": "string"}}},
        permission=Permission.AUTO,
        handler=lambda i: str(i.get("msg", "")),
    )


def test_register_and_get():
    registry = ToolRegistry()
    registry.register(_spec())
    assert registry.get("echo").name == "echo"
    assert registry.names() == ["echo"]


def test_duplicate_name_rejected():
    registry = ToolRegistry()
    registry.register(_spec())
    with pytest.raises(DuplicateToolError):
        registry.register(_spec())


def test_unknown_tool_raises():
    registry = ToolRegistry()
    with pytest.raises(UnknownToolError):
        registry.get("nope")


def test_to_api_tools_excludes_internal_fields():
    """Messages API 형식에는 명세만 나가야 한다 — handler/permission 누출 금지."""
    registry = ToolRegistry()
    registry.register(_spec())
    tools = registry.to_api_tools()
    assert tools == [
        {
            "name": "echo",
            "description": "테스트 도구",
            "input_schema": {"type": "object", "properties": {"msg": {"type": "string"}}},
        }
    ]
