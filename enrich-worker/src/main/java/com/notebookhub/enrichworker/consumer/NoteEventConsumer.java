package com.notebookhub.enrichworker.consumer;

import com.notebookhub.common.event.NoteCreatedEvent;
import com.notebookhub.common.event.NoteDeletedEvent;
import com.notebookhub.common.event.NoteEvent;
import com.notebookhub.common.event.NoteUpdatedEvent;
import com.notebookhub.enrichworker.enrichment.NoteCacheEvictor;
import com.notebookhub.enrichworker.enrichment.NoteEnricher;
import com.notebookhub.enrichworker.enrichment.NoteEnrichmentRepository;
import com.notebookhub.enrichworker.idempotency.IdempotencyGuard;
import io.micrometer.core.instrument.MeterRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.DltHandler;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.retrytopic.DltStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

@Component
public class NoteEventConsumer {

    private static final Logger log = LoggerFactory.getLogger(NoteEventConsumer.class);

    private final IdempotencyGuard guard;
    private final NoteEnricher enricher;
    private final NoteCacheEvictor cacheEvictor;
    private final NoteEnrichmentRepository enrichmentRepository;
    private final MeterRegistry meterRegistry;

    public NoteEventConsumer(IdempotencyGuard guard,
                             NoteEnricher enricher,
                             NoteCacheEvictor cacheEvictor,
                             NoteEnrichmentRepository enrichmentRepository,
                             MeterRegistry meterRegistry) {
        this.guard = guard;
        this.enricher = enricher;
        this.cacheEvictor = cacheEvictor;
        this.enrichmentRepository = enrichmentRepository;
        this.meterRegistry = meterRegistry;
    }

    // 이벤트 타입명 — 메트릭 태그로 안전(sealed 3종 고정, 카디널리티 안전)
    private static String typeOf(NoteEvent event) {
        return switch (event) {
            case NoteCreatedEvent c -> "NoteCreated";
            case NoteUpdatedEvent u -> "NoteUpdated";
            case NoteDeletedEvent d -> "NoteDeleted";
        };
    }

    @RetryableTopic(
            attempts = "3",
            backoff = @Backoff(delay = 500, multiplier = 2.0),
            dltStrategy = DltStrategy.FAIL_ON_ERROR,
            dltTopicSuffix = ".dlq"
    )
    @KafkaListener(
            topics = "${notebook.kafka.topics.note-events}",
            groupId = "${notebook.kafka.consumer.group-id}"
    )
    public void handle(
            NoteEvent event,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset
    ) {
        String type = typeOf(event);

        if (guard.alreadyProcessed(event.eventId())) {
            log.info("duplicate skipped eventId={} noteId={}", event.eventId(), event.noteId());
            return;
        }

        String kind = switch (event) {
            case NoteCreatedEvent c -> {
                if (c.title() != null && c.title().contains("FAIL")) {
                    throw new IllegalStateException("simulated processing failure for title=" + c.title());
                }
                yield enrichAndEvict(c.noteId());
            }
            case NoteUpdatedEvent u -> enrichAndEvict(u.noteId());
            case NoteDeletedEvent d -> {
                // 노트는 이미 삭제됨 — note-api도 자체 evict하지만 여기서도 방어적으로 evict
                cacheEvictor.evict(d.ownerId(), d.noteId());
                yield "deleted, cache evicted";
            }
        };

        boolean marked = guard.markIfFirst(event.eventId(), type, event.noteId());
        if (!marked) {
            log.info("race-condition duplicate detected after processing eventId={}", event.eventId());
            return;
        }

        log.info("processed partition={} offset={} eventId={} noteId={} kind=[{}]",
                partition, offset, event.eventId(), event.noteId(), kind);
    }

    @DltHandler
    public void handleDlt(
            NoteEvent event,
            @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
            @Header(KafkaHeaders.OFFSET) long offset,
            @Header(KafkaHeaders.EXCEPTION_MESSAGE) String errorMessage
    ) {
        // 재시도 소진 → DLT 진입. 파이프라인 사망 신호라 알람 1순위 메트릭.
        // type 태그는 sealed 3종 고정이라 카디널리티 안전.
        meterRegistry.counter("enrich.dlt", "type", typeOf(event)).increment();
        log.error("DLT partition={} offset={} eventId={} noteId={} error={}",
                partition, offset, event.eventId(), event.noteId(), errorMessage);
        try {
            // 재시도 소진 → 사용자가 상태를 볼 수 있게 FAILED 마킹 (삭제된 노트면 0건 갱신)
            enrichmentRepository.markFailed(event.noteId());
        } catch (RuntimeException e) {
            log.error("failed to mark note as FAILED noteId={}", event.noteId(), e);
        }
    }

    private String enrichAndEvict(java.util.UUID noteId) {
        // enrich()가 커밋된 뒤에 evict — 커밋 전에 evict하면 동시 조회가 옛 값을 재캐싱한다
        return enricher.enrich(noteId)
                .map(ownerId -> {
                    cacheEvictor.evict(ownerId, noteId);
                    return "enriched, cache evicted";
                })
                .orElse("note gone, skipped");
    }
}
