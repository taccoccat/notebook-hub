package com.notebookhub.noteapi.service;

import com.notebookhub.noteapi.config.CacheConfig;
import com.notebookhub.noteapi.domain.Note;
import com.notebookhub.noteapi.dto.CreateNoteRequest;
import com.notebookhub.noteapi.dto.NoteResponse;
import com.notebookhub.noteapi.dto.UpdateNoteRequest;
import com.notebookhub.noteapi.event.NoteEventFactory;
import com.notebookhub.noteapi.exception.NoteNotFoundException;
import com.notebookhub.noteapi.repository.NoteRepository;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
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
        eventPublisher.publishEvent(NoteEventFactory.created(saved));
        return saved;
    }

    // 캐시는 엔티티가 아니라 DTO — detached 엔티티를 캐시에서 꺼내 쓰면
    // lazy 로딩·더티 체킹이 전부 깨진다. 엔티티가 필요한 내부 로직은 get()을 그대로 사용.
    // 키에 ownerId 포함 필수: id만 쓰면 캐시 히트가 소유권 검증을 우회한다.
    @Cacheable(cacheNames = CacheConfig.NOTE_CACHE, key = "#ownerId + ':' + #id", sync = true)
    public NoteResponse getResponse(UUID ownerId, UUID id) {
        return NoteResponse.from(get(ownerId, id));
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
    @CacheEvict(cacheNames = CacheConfig.NOTE_CACHE, key = "#ownerId + ':' + #id")
    public Note update(UUID ownerId, UUID id, UpdateNoteRequest req) {
        Note note = get(ownerId, id);
        note.update(req.title(), req.content(), req.type(), req.sourceUrl());
        note.replaceTags(req.tags() != null ? req.tags() : Set.of());
        eventPublisher.publishEvent(NoteEventFactory.updated(note));
        return note;
    }

    @Transactional
    @CacheEvict(cacheNames = CacheConfig.NOTE_CACHE, key = "#ownerId + ':' + #id")
    public void delete(UUID ownerId, UUID id) {
        Note note = get(ownerId, id);
        noteRepository.delete(note);
        eventPublisher.publishEvent(NoteEventFactory.deleted(note.getId(), note.getOwnerId()));
    }
}
