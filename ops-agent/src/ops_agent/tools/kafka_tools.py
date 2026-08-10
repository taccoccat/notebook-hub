"""Kafka 도구 — 컨슈머 그룹 lag 조회, DLQ 메시지 미리보기.

둘 다 read-only: 커밋 없이 조회만 한다. DLQ 미리보기는 임시 컨슈머로 파티션 끝에서
limit개만 읽고 닫는다 (enable.auto.commit=False라 기존 그룹 오프셋에 영향 없음).
"""

from __future__ import annotations

import json
import uuid

from confluent_kafka import Consumer, ConsumerGroupTopicPartitions, KafkaException, TopicPartition
from confluent_kafka.admin import AdminClient

from ops_agent.harness.executor import TransientToolError

# localhost가 ::1로도 풀리는데 컨테이너는 IPv4만 리슨 — IPv6 접속 실패 노이즈 로그 방지
_COMMON_CONF = {"broker.address.family": "v4"}


def _peek_consumer(bootstrap: str) -> Consumer:
    return Consumer(
        {
            **_COMMON_CONF,
            "bootstrap.servers": bootstrap,
            # 조회 전용 임시 그룹 — 실제 컨슈머 그룹 오프셋을 건드리지 않는다
            "group.id": f"ops-agent-peek-{uuid.uuid4().hex[:8]}",
            "enable.auto.commit": False,
            "auto.offset.reset": "earliest",
        }
    )


def get_consumer_lag(bootstrap: str, group: str) -> str:
    admin = AdminClient({**_COMMON_CONF, "bootstrap.servers": bootstrap})
    try:
        futures = admin.list_consumer_group_offsets(
            [ConsumerGroupTopicPartitions(group)], request_timeout=5.0
        )
        group_offsets = futures[group].result(timeout=5.0)
    except KafkaException as e:
        raise TransientToolError(f"Kafka 오프셋 조회 실패: {e}") from e

    committed: list[TopicPartition] = group_offsets.topic_partitions or []
    if not committed:
        return f"컨슈머 그룹 '{group}'의 커밋된 오프셋이 없습니다 (그룹 미존재 또는 미소비)."

    consumer = _peek_consumer(bootstrap)
    try:
        lines = [f"컨슈머 그룹 '{group}' lag:"]
        total_lag = 0
        for tp in sorted(committed, key=lambda t: (t.topic, t.partition)):
            if tp.offset < 0:  # OFFSET_INVALID 등 — 커밋 이력 없음
                lines.append(f"  {tp.topic}[{tp.partition}] committed=없음")
                continue
            _low, high = consumer.get_watermark_offsets(
                TopicPartition(tp.topic, tp.partition), timeout=5.0
            )
            lag = max(high - tp.offset, 0)
            total_lag += lag
            lines.append(
                f"  {tp.topic}[{tp.partition}] committed={tp.offset} end={high} lag={lag}"
            )
        lines.append(f"  총 lag = {total_lag}")
        return "\n".join(lines)
    finally:
        consumer.close()


def list_dlq_messages(bootstrap: str, topic: str, limit: int = 10) -> str:
    limit = max(1, min(limit, 20))
    consumer = _peek_consumer(bootstrap)
    try:
        metadata = consumer.list_topics(topic, timeout=5.0)
        topic_meta = metadata.topics.get(topic)
        if topic_meta is None or topic_meta.error is not None:
            return f"토픽 '{topic}'을 찾을 수 없습니다."

        # 각 파티션 끝에서 limit개 이전 지점부터 읽는다
        assignments: list[TopicPartition] = []
        total_available = 0
        for partition_id in topic_meta.partitions:
            low, high = consumer.get_watermark_offsets(
                TopicPartition(topic, partition_id), timeout=5.0
            )
            total_available += high - low
            if high > low:
                start = max(low, high - limit)
                assignments.append(TopicPartition(topic, partition_id, start))

        if total_available == 0:
            return f"DLQ '{topic}'이 비어 있습니다."

        consumer.assign(assignments)
        messages: list[str] = []
        empty_polls = 0
        while len(messages) < limit and empty_polls < 5:
            msg = consumer.poll(timeout=1.0)
            if msg is None:
                empty_polls += 1
                continue
            if msg.error():
                continue
            raw = msg.value()
            body = raw.decode("utf-8", errors="replace") if raw else ""
            try:
                body = json.dumps(json.loads(body), ensure_ascii=False)
            except (json.JSONDecodeError, TypeError):
                pass
            messages.append(f"  [{msg.partition()}@{msg.offset()}] {body[:500]}")

        header = f"DLQ '{topic}' 메시지 (전체 약 {total_available}건 중 최근 {len(messages)}건):"
        return "\n".join([header, *messages])
    except KafkaException as e:
        raise TransientToolError(f"Kafka 조회 실패: {e}") from e
    finally:
        consumer.close()
