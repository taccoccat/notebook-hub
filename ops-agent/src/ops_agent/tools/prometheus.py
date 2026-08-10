"""read_metric — Prometheus instant query.

응답을 사람이 읽는 포맷으로 압축해서 돌려준다. 원본 JSON을 그대로 주면 LLM 컨텍스트가
낭비되고, 시계열이 많은 쿼리는 폭발할 수 있어 상위 N개로 자른다.
"""

from __future__ import annotations

from typing import Any

import httpx

from ops_agent.harness.executor import TransientToolError

MAX_SERIES = 20


def read_metric(client: httpx.Client, base_url: str, query: str) -> str:
    try:
        resp = client.get(f"{base_url}/api/v1/query", params={"query": query}, timeout=5.0)
    except httpx.TransportError as e:
        raise TransientToolError(f"Prometheus 접속 실패: {e}") from e

    if resp.status_code != 200:
        return f"Prometheus 오류 (HTTP {resp.status_code}): {resp.text[:300]}"

    body = resp.json()
    if body.get("status") != "success":
        return f"쿼리 실패: {body.get('error', 'unknown')}"

    result: list[dict[str, Any]] = body["data"]["result"]
    if not result:
        return f"쿼리 결과 없음: {query}"

    lines = [f"쿼리: {query} (결과 {len(result)}개 시계열)"]
    for series in result[:MAX_SERIES]:
        metric = series.get("metric", {})
        name = metric.pop("__name__", "")
        labels = ",".join(f'{k}="{v}"' for k, v in sorted(metric.items()))
        value = series.get("value", [None, "?"])[1]
        lines.append(f"  {name}{{{labels}}} = {value}")
    if len(result) > MAX_SERIES:
        lines.append(f"  ... 외 {len(result) - MAX_SERIES}개 시계열 생략")
    return "\n".join(lines)
