"""도구 명세(JSON Schema) 정의와 레지스트리 배선.

description은 LLM이 '언제 이 도구를 쓸지' 판단하는 근거다 — 무엇을 하는지만이 아니라
언제 호출해야 하는지를 명시한다 (should-call rate에 실측 효과가 있는 부분).
"""

from __future__ import annotations

from typing import Any

import httpx

from ops_agent.config import Settings
from ops_agent.harness.permission import Permission
from ops_agent.harness.registry import ToolRegistry, ToolSpec
from ops_agent.tools import kafka_tools, loki, postgres, prometheus


def build_registry(settings: Settings, http_client: httpx.Client | None = None) -> ToolRegistry:
    client = http_client or httpx.Client()
    registry = ToolRegistry()

    def _read_metric(tool_input: dict[str, Any]) -> str:
        return prometheus.read_metric(client, settings.prometheus_url, tool_input["query"])

    registry.register(
        ToolSpec(
            name="read_metric",
            description=(
                "Prometheus에 PromQL instant query를 실행한다. "
                "에러율·처리량·rate limit 거부(ratelimit_rejected_total)·DLT 진입"
                "(enrich_dlt_total)·캐시 히트율(cache_gets_total) 같은 수치 확인이 "
                "필요할 때 호출한다."
            ),
            input_schema={
                "type": "object",
                "properties": {
                    "query": {"type": "string", "description": "PromQL 쿼리"},
                },
                "required": ["query"],
            },
            permission=Permission.AUTO,
            handler=_read_metric,
        )
    )

    def _query_log(tool_input: dict[str, Any]) -> str:
        return loki.query_log(
            client,
            settings.loki_url,
            service=tool_input["service"],
            level=tool_input.get("level"),
            minutes=tool_input.get("minutes", 5),
            limit=tool_input.get("limit", 50),
        )

    registry.register(
        ToolSpec(
            name="query_log",
            description=(
                "Loki에서 서비스 로그를 조회한다. 메트릭에서 이상 징후를 발견한 뒤 "
                "원인이 되는 에러 메시지·스택트레이스를 확인할 때 호출한다."
            ),
            input_schema={
                "type": "object",
                "properties": {
                    "service": {
                        "type": "string",
                        "enum": ["note-api", "enrich-worker"],
                        "description": "조회할 서비스 (loki4j app 라벨)",
                    },
                    "level": {
                        "type": "string",
                        "enum": ["ERROR", "WARN", "INFO"],
                        "description": "로그 레벨 필터 (생략 시 전체)",
                    },
                    "minutes": {"type": "integer", "description": "조회 범위(분), 기본 5"},
                    "limit": {"type": "integer", "description": "최대 줄 수, 기본 50"},
                },
                "required": ["service"],
            },
            permission=Permission.AUTO,
            handler=_query_log,
        )
    )

    def _get_consumer_lag(tool_input: dict[str, Any]) -> str:
        return kafka_tools.get_consumer_lag(
            settings.kafka_bootstrap, tool_input.get("group", settings.consumer_group)
        )

    registry.register(
        ToolSpec(
            name="get_consumer_lag",
            description=(
                "Kafka 컨슈머 그룹의 파티션별 lag(미처리 메시지 수)을 조회한다. "
                "이벤트 처리 지연이 의심될 때 가장 먼저 호출한다."
            ),
            input_schema={
                "type": "object",
                "properties": {
                    "group": {
                        "type": "string",
                        "description": f"컨슈머 그룹 ID (기본: {settings.consumer_group})",
                    },
                },
            },
            permission=Permission.AUTO,
            handler=_get_consumer_lag,
        )
    )

    def _list_dlq_messages(tool_input: dict[str, Any]) -> str:
        return kafka_tools.list_dlq_messages(
            settings.kafka_bootstrap, settings.dlq_topic, limit=tool_input.get("limit", 10)
        )

    registry.register(
        ToolSpec(
            name="list_dlq_messages",
            description=(
                f"DLQ 토픽({settings.dlq_topic})의 최근 메시지를 미리본다. "
                "DLT 진입 메트릭이 올랐거나 처리 실패의 실제 페이로드를 확인할 때 호출한다. "
                "오프셋을 커밋하지 않으므로 재처리에 영향을 주지 않는다."
            ),
            input_schema={
                "type": "object",
                "properties": {
                    "limit": {"type": "integer", "description": "최대 건수 (기본 10, 최대 20)"},
                },
            },
            permission=Permission.AUTO,
            handler=_list_dlq_messages,
        )
    )

    def _explain_query(tool_input: dict[str, Any]) -> str:
        return postgres.explain_query(settings.postgres_dsn, tool_input["sql"])

    registry.register(
        ToolSpec(
            name="explain_query",
            description=(
                "PostgreSQL에서 SELECT 쿼리의 실행 계획(EXPLAIN ANALYZE)을 확인한다. "
                "느린 쿼리·인덱스 미사용이 의심될 때 호출한다. SELECT만 허용되며 "
                "실행 후 rollback된다."
            ),
            input_schema={
                "type": "object",
                "properties": {
                    "sql": {"type": "string", "description": "분석할 SELECT 쿼리"},
                },
                "required": ["sql"],
            },
            permission=Permission.AUTO,
            handler=_explain_query,
        )
    )

    return registry
