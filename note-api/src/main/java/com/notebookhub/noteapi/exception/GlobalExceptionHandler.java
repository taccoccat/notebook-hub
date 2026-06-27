package com.notebookhub.noteapi.exception;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

import java.net.URI;
import java.util.List;
import java.util.Map;

@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    private static final URI TYPE_NOT_FOUND = URI.create("https://notebook-hub.dev/errors/not-found");
    private static final URI TYPE_VALIDATION = URI.create("https://notebook-hub.dev/errors/validation");
    private static final URI TYPE_BAD_REQUEST = URI.create("https://notebook-hub.dev/errors/bad-request");
    private static final URI TYPE_INTERNAL = URI.create("https://notebook-hub.dev/errors/internal");

    @ExceptionHandler(NoteNotFoundException.class)
    public ProblemDetail handleNoteNotFound(NoteNotFoundException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, ex.getMessage());
        pd.setType(TYPE_NOT_FOUND);
        pd.setTitle("Note not found");
        pd.setProperty("noteId", ex.getNoteId());
        return pd;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException ex) {
        List<Map<String, Object>> errors = ex.getBindingResult().getFieldErrors().stream()
                .map(this::fieldErrorToMap)
                .toList();
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Validation failed");
        pd.setType(TYPE_VALIDATION);
        pd.setTitle("Validation failed");
        pd.setProperty("errors", errors);
        return pd;
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    public ProblemDetail handleMissingHeader(MissingRequestHeaderException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Missing required header: " + ex.getHeaderName()
        );
        pd.setType(TYPE_BAD_REQUEST);
        pd.setTitle("Missing request header");
        pd.setProperty("header", ex.getHeaderName());
        return pd;
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ProblemDetail handleUnreadable(HttpMessageNotReadableException ex) {
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Malformed request body"
        );
        pd.setType(TYPE_BAD_REQUEST);
        pd.setTitle("Malformed request body");
        Throwable cause = ex.getMostSpecificCause();
        if (cause != null && cause != ex) {
            pd.setProperty("cause", cause.getMessage());
        }
        return pd;
    }

    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ProblemDetail handleTypeMismatch(MethodArgumentTypeMismatchException ex) {
        String requiredType = ex.getRequiredType() != null ? ex.getRequiredType().getSimpleName() : "unknown";
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.BAD_REQUEST,
                "Parameter '" + ex.getName() + "' must be of type " + requiredType
        );
        pd.setType(TYPE_BAD_REQUEST);
        pd.setTitle("Invalid parameter type");
        pd.setProperty("parameter", ex.getName());
        pd.setProperty("requiredType", requiredType);
        return pd;
    }

    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnknown(Exception ex) {
        log.error("Unhandled exception", ex);
        ProblemDetail pd = ProblemDetail.forStatusAndDetail(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Internal server error"
        );
        pd.setType(TYPE_INTERNAL);
        pd.setTitle("Internal server error");
        return pd;
    }

    private Map<String, Object> fieldErrorToMap(FieldError fe) {
        return Map.of(
                "field", fe.getField(),
                "rejectedValue", fe.getRejectedValue() == null ? "null" : fe.getRejectedValue(),
                "message", fe.getDefaultMessage() == null ? "invalid" : fe.getDefaultMessage()
        );
    }
}
