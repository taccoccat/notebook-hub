-- note-api의 Flyway(V1__init_notes.sql)가 만드는 공유 테이블을 테스트에서 재현.
-- 운영에서는 note-api가 이 스키마의 소유자이고 enrich-worker는 read/update만 한다.
CREATE TABLE public.notes (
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

CREATE TABLE public.note_tags (
    note_id  UUID         NOT NULL REFERENCES public.notes(id) ON DELETE CASCADE,
    tag      VARCHAR(100) NOT NULL,
    PRIMARY KEY (note_id, tag)
);
