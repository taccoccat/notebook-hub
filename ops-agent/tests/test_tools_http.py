"""Prometheus/Loki 도구 포맷팅 테스트 — httpx.MockTransport로 HTTP를 mock한다."""

from __future__ import annotations

import json

import httpx
import pytest

from ops_agent.harness.executor import TransientToolError
from ops_agent.tools import loki, prometheus


def _client(handler) -> httpx.Client:
    return httpx.Client(transport=httpx.MockTransport(handler))


def test_read_metric_formats_vector():
    payload = {
        "status": "success",
        "data": {
            "resultType": "vector",
            "result": [
                {
                    "metric": {"__name__": "up", "job": "note-api", "instance": "host:8081"},
                    "value": [1723300000, "1"],
                }
            ],
        },
    }
    client = _client(lambda req: httpx.Response(200, json=payload))
    out = prometheus.read_metric(client, "http://prom", "up")
    assert 'up{instance="host:8081",job="note-api"} = 1' in out


def test_read_metric_empty_result():
    payload = {"status": "success", "data": {"resultType": "vector", "result": []}}
    client = _client(lambda req: httpx.Response(200, json=payload))
    out = prometheus.read_metric(client, "http://prom", "nope")
    assert "결과 없음" in out


def test_read_metric_connection_error_is_transient():
    def handler(req):
        raise httpx.ConnectError("refused")

    client = _client(handler)
    with pytest.raises(TransientToolError):
        prometheus.read_metric(client, "http://prom", "up")


def test_query_log_builds_selector_and_formats():
    captured = {}

    def handler(req: httpx.Request) -> httpx.Response:
        captured["query"] = req.url.params["query"]
        payload = {
            "data": {
                "result": [
                    {
                        "values": [
                            ["1723300001000000000", "ERROR duplicate key"],
                            ["1723300000000000000", "INFO started"],
                        ]
                    }
                ]
            }
        }
        return httpx.Response(200, json=payload)

    client = _client(handler)
    out = loki.query_log(client, "http://loki", service="enrich-worker", level="error")
    assert captured["query"] == '{app="enrich-worker", level="ERROR"}'
    assert "ERROR duplicate key" in out
    # 최신순 정렬 확인
    assert out.index("duplicate key") < out.index("started")


def test_query_log_no_results():
    payload = {"data": {"result": []}}
    client = _client(lambda req: httpx.Response(200, json=json.loads(json.dumps(payload))))
    out = loki.query_log(client, "http://loki", service="note-api")
    assert "로그 없음" in out
