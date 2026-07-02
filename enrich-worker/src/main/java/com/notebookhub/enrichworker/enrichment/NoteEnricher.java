package com.notebookhub.enrichworker.enrichment;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class NoteEnricher {

    private static final Logger log = LoggerFactory.getLogger(NoteEnricher.class);

    private final NoteEnrichmentRepository repository;
    private final TagExtractor tagExtractor;
    private final Summarizer summarizer;

    public NoteEnricher(NoteEnrichmentRepository repository,
                        TagExtractor tagExtractor,
                        Summarizer summarizer) {
        this.repository = repository;
        this.tagExtractor = tagExtractor;
        this.summarizer = summarizer;
    }

    /**
     * 이벤트는 noteId만 신뢰하고 내용은 DB에서 read-back (thin event 방식).
     * 이벤트가 AFTER_COMMIT으로 발행되므로 여기서 읽는 내용은 항상 발행 시점 이후 상태 —
     * 오히려 이벤트에 content를 실어 나르는 것보다 최신이다.
     *
     * @return 노트가 이미 삭제돼 스킵했으면 empty, 처리했으면 ownerId (캐시 무효화용)
     */
    @Transactional
    public Optional<UUID> enrich(UUID noteId) {
        Optional<NoteEnrichmentRepository.NoteRow> found = repository.findNote(noteId);
        if (found.isEmpty()) {
            log.info("note already gone, skipping enrichment noteId={}", noteId);
            return Optional.empty();
        }
        NoteEnrichmentRepository.NoteRow note = found.get();

        Set<String> tags = tagExtractor.extract(note.title(), note.content());
        String summary = summarizer.summarize(note.content());

        repository.applyEnrichment(noteId, summary, tags);
        log.info("enriched noteId={} tags={} summaryLength={}",
                noteId, tags, summary == null ? 0 : summary.length());
        return Optional.of(note.ownerId());
    }
}
