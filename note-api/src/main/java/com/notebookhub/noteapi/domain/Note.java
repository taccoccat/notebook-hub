package com.notebookhub.noteapi.domain;

import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.EntityListeners;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.Table;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.jpa.domain.support.AuditingEntityListener;

import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

@Entity
@Table(name = "notes")
@EntityListeners(AuditingEntityListener.class)
public class Note {

    @Id
    @Column(name = "id", columnDefinition = "uuid")
    private UUID id;

    @Column(name = "owner_id", nullable = false, columnDefinition = "uuid")
    private UUID ownerId;

    @Column(name = "title", nullable = false, length = 500)
    private String title;

    @Column(name = "content", columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false, length = 20)
    private NoteType type;

    @Column(name = "source_url", length = 2048)
    private String sourceUrl;

    @ElementCollection(fetch = FetchType.EAGER)
    @CollectionTable(
            name = "note_tags",
            joinColumns = @JoinColumn(name = "note_id")
    )
    @Column(name = "tag", length = 100)
    private Set<String> tags = new HashSet<>();

    @Column(name = "summary", columnDefinition = "TEXT")
    private String summary;

    @Enumerated(EnumType.STRING)
    @Column(name = "enrichment_status", nullable = false, length = 20)
    private EnrichmentStatus enrichmentStatus = EnrichmentStatus.PENDING;

    @CreatedDate
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @LastModifiedDate
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Note() {}

    public static Note create(UUID ownerId, String title, String content, NoteType type, String sourceUrl) {
        Note note = new Note();
        note.id = UUID.randomUUID();
        note.ownerId = ownerId;
        note.title = title;
        note.content = content;
        note.type = type;
        note.sourceUrl = sourceUrl;
        note.enrichmentStatus = EnrichmentStatus.PENDING;
        return note;
    }

    public void update(String title, String content, NoteType type, String sourceUrl) {
        this.title = title;
        this.content = content;
        this.type = type;
        this.sourceUrl = sourceUrl;
        this.enrichmentStatus = EnrichmentStatus.PENDING;
    }

    public void replaceTags(Set<String> newTags) {
        this.tags.clear();
        if (newTags != null) {
            this.tags.addAll(newTags);
        }
    }

    public UUID getId() { return id; }
    public UUID getOwnerId() { return ownerId; }
    public String getTitle() { return title; }
    public String getContent() { return content; }
    public NoteType getType() { return type; }
    public String getSourceUrl() { return sourceUrl; }
    public Set<String> getTags() { return tags; }
    public String getSummary() { return summary; }
    public EnrichmentStatus getEnrichmentStatus() { return enrichmentStatus; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
}
