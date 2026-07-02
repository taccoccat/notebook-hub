package com.notebookhub.enrichworker.enrichment;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * note-api 소유 테이블(public.notes)에 대한 최소 접근.
 * JPA 엔티티를 복제하면 두 서비스의 스키마 정의가 갈라질 때 조용히 깨진다 —
 * 필요한 컬럼만 JDBC로 읽고 쓴다. currentSchema=enrich_worker이므로 항상 public. 한정.
 */
@Repository
public class NoteEnrichmentRepository {

    public record NoteRow(UUID ownerId, String title, String content) {
    }

    private static final String FIND_SQL =
            "SELECT owner_id, title, content FROM public.notes WHERE id = ?";

    private static final String UPDATE_NOTE_SQL = """
            UPDATE public.notes
            SET summary = ?, enrichment_status = ?, updated_at = NOW()
            WHERE id = ?
            """;

    private static final String INSERT_TAG_SQL = """
            INSERT INTO public.note_tags (note_id, tag)
            VALUES (?, ?)
            ON CONFLICT (note_id, tag) DO NOTHING
            """;

    private static final String MARK_FAILED_SQL = """
            UPDATE public.notes
            SET enrichment_status = 'FAILED', updated_at = NOW()
            WHERE id = ?
            """;

    private final JdbcTemplate jdbcTemplate;

    public NoteEnrichmentRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public Optional<NoteRow> findNote(UUID noteId) {
        return jdbcTemplate.query(FIND_SQL,
                        (rs, rowNum) -> new NoteRow(
                                UUID.fromString(rs.getString("owner_id")),
                                rs.getString("title"),
                                rs.getString("content")),
                        noteId)
                .stream().findFirst();
    }

    /** 태그는 덮어쓰지 않고 union — 사용자가 직접 단 태그를 enrichment가 지우면 안 됨 */
    public void applyEnrichment(UUID noteId, String summary, Set<String> tags) {
        jdbcTemplate.update(UPDATE_NOTE_SQL, summary, "COMPLETED", noteId);
        for (String tag : tags) {
            jdbcTemplate.update(INSERT_TAG_SQL, noteId, tag);
        }
    }

    public void markFailed(UUID noteId) {
        jdbcTemplate.update(MARK_FAILED_SQL, noteId);
    }
}
