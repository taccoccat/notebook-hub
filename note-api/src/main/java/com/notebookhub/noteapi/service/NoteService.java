package com.notebookhub.noteapi.service;

import com.notebookhub.noteapi.domain.Note;
import com.notebookhub.noteapi.dto.CreateNoteRequest;
import com.notebookhub.noteapi.dto.UpdateNoteRequest;
import com.notebookhub.noteapi.event.NoteCreatedEvent;
import com.notebookhub.noteapi.event.NoteDeletedEvent;
import com.notebookhub.noteapi.event.NoteUpdatedEvent;
import com.notebookhub.noteapi.exception.NoteNotFoundException;
import com.notebookhub.noteapi.repository.NoteRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Set;
import java.util.UUID;

@Service
@Transactional(readOnly = true)
public class NoteService {

    private final NoteRepository noteRepository;
    private final ApplicationEventPublisher eventPublisher;

    public NoteService(NoteRepository noteRepository,
                       ApplicationEventPublisher eventPublisher) {
        this.noteRepository = noteRepository;
        this.eventPublisher = eventPublisher;
    }

    @Transactional
    public Note create(UUID ownerId, CreateNoteRequest req) {
        Note note = Note.create(ownerId, req.title(), req.content(), req.type(), req.sourceUrl());
        if (req.tags() != null) {
            note.replaceTags(req.tags());
        }
        Note saved = noteRepository.save(note);
        eventPublisher.publishEvent(NoteCreatedEvent.from(saved));
        return saved;
    }

    public Note get(UUID ownerId, UUID id) {
        Note note = noteRepository.findById(id)
                .orElseThrow(() -> new NoteNotFoundException(id));
        if (!note.getOwnerId().equals(ownerId)) {
            throw new NoteNotFoundException(id);
        }
        return note;
    }

    public Page<Note> search(UUID ownerId, String tag, String q, Pageable pageable) {
        return noteRepository.search(
                ownerId,
                tag == null ? "" : tag,
                q == null ? "" : q,
                pageable
        );
    }

    @Transactional
    public Note update(UUID ownerId, UUID id, UpdateNoteRequest req) {
        Note note = get(ownerId, id);
        note.update(req.title(), req.content(), req.type(), req.sourceUrl());
        note.replaceTags(req.tags() != null ? req.tags() : Set.of());
        eventPublisher.publishEvent(NoteUpdatedEvent.from(note));
        return note;
    }

    @Transactional
    public void delete(UUID ownerId, UUID id) {
        Note note = get(ownerId, id);
        noteRepository.delete(note);
        eventPublisher.publishEvent(NoteDeletedEvent.of(note.getId(), note.getOwnerId()));
    }
}
