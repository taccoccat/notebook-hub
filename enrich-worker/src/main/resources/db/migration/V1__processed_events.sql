CREATE TABLE processed_events (
    event_id      UUID        PRIMARY KEY,
    event_type    VARCHAR(50) NOT NULL,
    note_id       UUID        NOT NULL,
    processed_at  TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_processed_events_note_id ON processed_events (note_id);
