CREATE TABLE notes (
    id                 UUID         PRIMARY KEY,
    owner_id           UUID         NOT NULL,
    title              VARCHAR(500) NOT NULL,
    content            TEXT,
    type               VARCHAR(20)  NOT NULL,
    source_url         VARCHAR(2048),
    summary            TEXT,
    enrichment_status  VARCHAR(20)  NOT NULL DEFAULT 'PENDING',
    created_at         TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at         TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_notes_owner_created
    ON notes (owner_id, created_at DESC);

CREATE INDEX idx_notes_status
    ON notes (enrichment_status)
    WHERE enrichment_status <> 'COMPLETED';

CREATE TABLE note_tags (
    note_id  UUID         NOT NULL REFERENCES notes(id) ON DELETE CASCADE,
    tag      VARCHAR(100) NOT NULL,
    PRIMARY KEY (note_id, tag)
);

CREATE INDEX idx_note_tags_tag ON note_tags (tag);
