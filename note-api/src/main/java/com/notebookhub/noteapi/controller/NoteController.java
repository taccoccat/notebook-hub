package com.notebookhub.noteapi.controller;

import com.notebookhub.noteapi.domain.Note;
import com.notebookhub.noteapi.dto.CreateNoteRequest;
import com.notebookhub.noteapi.dto.NoteResponse;
import com.notebookhub.noteapi.dto.UpdateNoteRequest;
import com.notebookhub.noteapi.service.NoteService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notes")
public class NoteController {

    private final NoteService noteService;

    public NoteController(NoteService noteService) {
        this.noteService = noteService;
    }

    @PostMapping
    public ResponseEntity<NoteResponse> create(
            @RequestHeader("X-User-Id") UUID ownerId,
            @Valid @RequestBody CreateNoteRequest req
    ) {
        Note note = noteService.create(ownerId, req);
        URI location = UriComponentsBuilder.fromPath("/api/v1/notes/{id}")
                .buildAndExpand(note.getId())
                .toUri();
        return ResponseEntity.created(location).body(NoteResponse.from(note));
    }

    @GetMapping("/{id}")
    public NoteResponse get(
            @RequestHeader("X-User-Id") UUID ownerId,
            @PathVariable UUID id
    ) {
        return NoteResponse.from(noteService.get(ownerId, id));
    }

    @GetMapping
    public Page<NoteResponse> search(
            @RequestHeader("X-User-Id") UUID ownerId,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) String q,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable
    ) {
        return noteService.search(ownerId, tag, q, pageable).map(NoteResponse::from);
    }

    @PutMapping("/{id}")
    public NoteResponse update(
            @RequestHeader("X-User-Id") UUID ownerId,
            @PathVariable UUID id,
            @Valid @RequestBody UpdateNoteRequest req
    ) {
        return NoteResponse.from(noteService.update(ownerId, id, req));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> delete(
            @RequestHeader("X-User-Id") UUID ownerId,
            @PathVariable UUID id
    ) {
        noteService.delete(ownerId, id);
        return ResponseEntity.noContent().build();
    }
}
