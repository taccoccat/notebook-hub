"""query_log — Loki 로그 범위 조회.

loki4j가 붙이는 라벨은 app/host/level (HANDOFF 참고). service는 app 라벨로,
level은 level 라벨로 매칭한다.
"""

from __future__ import annotations

import time

import httpx

from ops_agent.harness.executor import TransientToolError

MAX_LINES = 50


def query_log(
    client: httpx.Client,
    base_url: str,
    service: str,
    level: str | None = None,
    minutes: int = 5,
    limit: int = MAX_LINES,
) -> str:
    selector = f'{{app="{service}"' + (f', level="{level.upper()}"' if level else "") + "}"
    now_ns = time.time_ns()
    params = {
        "query": selector,
        "start": str(now_ns - minutes * 60 * 1_000_000_000),
        "end": str(now_ns),
        "limit": str(min(limit, MAX_LINES)),
        "direction": "backward",  # 최신 로그부터
    }
    try:
        resp = client.get(f"{base_url}/loki/api/v1/query_range", params=params, timeout=5.0)
    except httpx.TransportError as e:
        raise TransientToolError(f"Loki 접속 실패: {e}") from e

    if resp.status_code != 200:
        return f"Loki 오류 (HTTP {resp.status_code}): {resp.text[:300]}"

    streams = resp.json().get("data", {}).get("result", [])
    if not streams:
        return f"최근 {minutes}분간 {selector} 로그 없음"

    # (ns 타임스탬프, 라인)으로 모아 최신순 정렬 후 상한 적용
    entries: list[tuple[int, str]] = []
    for stream in streams:
        for ts, line in stream.get("values", []):
            entries.append((int(ts), line))
    entries.sort(reverse=True)
    entries = entries[: min(limit, MAX_LINES)]

    lines = [f"{selector} 최근 {minutes}분 로그 (최신순, {len(entries)}줄):"]
    for ts, line in entries:
        seconds = ts // 1_000_000_000
        hhmmss = time.strftime("%H:%M:%S", time.localtime(seconds))
        lines.append(f"  [{hhmmss}] {line.strip()}")
    return "\n".join(lines)
