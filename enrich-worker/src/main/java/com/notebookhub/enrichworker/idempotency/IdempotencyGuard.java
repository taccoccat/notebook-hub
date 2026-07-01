package com.notebookhub.enrichworker.idempotency;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
public class IdempotencyGuard {

    private static final Logger log = LoggerFactory.getLogger(IdempotencyGuard.class);

    private static final String EXISTS_SQL =
            "SELECT COUNT(*) FROM enrich_worker.processed_events WHERE event_id = ?";

    private static final String INSERT_SQL = """
            INSERT INTO enrich_worker.processed_events
                (event_id, event_type, note_id, processed_at)
            VALUES (?, ?, ?, NOW())
            ON CONFLICT (event_id) DO NOTHING
            """;

    private final JdbcTemplate jdbcTemplate;

    public IdempotencyGuard(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public boolean alreadyProcessed(UUID eventId) {
        Integer count = jdbcTemplate.queryForObject(EXISTS_SQL, Integer.class, eventId);
        return count != null && count > 0;
    }

    public boolean markIfFirst(UUID eventId, String eventType, UUID noteId) {
        int inserted = jdbcTemplate.update(INSERT_SQL, eventId, eventType, noteId);
        if (inserted == 0) {
            log.info("duplicate on insert eventId={} type={} noteId={}",
                    eventId, eventType, noteId);
            return false;
        }
        return true;
    }
}
