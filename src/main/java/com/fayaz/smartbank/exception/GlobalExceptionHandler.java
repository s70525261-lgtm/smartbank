package com.fayaz.smartbank.exception;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Central place to translate exceptions thrown anywhere in the
 * service/controller layer into clean, safe JSON error responses.
 *
 * Without this, an unhandled exception (e.g. "Insufficient account
 * balance", "Beneficiary not found") falls through to Spring Boot's
 * default error handling and comes back as a raw 500 with no useful
 * message for the frontend to display - and, depending on Spring
 * Boot error configuration, can leak internal details.
 *
 * IllegalArgumentException  -> 400 Bad Request   (bad/missing input,
 *                                                  "not found" lookups)
 * IllegalStateException     -> 409 Conflict      (valid input, but the
 *                                                  operation can't be
 *                                                  completed right now -
 *                                                  insufficient balance,
 *                                                  wrong transaction
 *                                                  status, frozen account)
 * Any other RuntimeException -> 400 Bad Request  (service layer in this
 *                                                  project throws plain
 *                                                  RuntimeException for
 *                                                  several "not found"
 *                                                  cases)
 * Anything else              -> 500              generic message only,
 *                                                  no internal details
 *                                                  exposed to the client
 */
@RestControllerAdvice
public class GlobalExceptionHandler {


    @ExceptionHandler(org.springframework.web.server.ResponseStatusException.class)
    public ResponseEntity<Map<String,Object>> handleStatus(org.springframework.web.server.ResponseStatusException ex){ return build(HttpStatus.valueOf(ex.getStatusCode().value()),ex.getReason()); }

    @ExceptionHandler(org.springframework.web.multipart.MaxUploadSizeExceededException.class)
    public ResponseEntity<Map<String,Object>> uploadTooLarge() { return build(HttpStatus.PAYLOAD_TOO_LARGE, "Each image must be 5 MB or smaller."); }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<Map<String, Object>> handleForbidden(AccessDeniedException ex) {
        return build(HttpStatus.FORBIDDEN, "You are not authorized to perform this operation.");
    }

    @ExceptionHandler(AuthenticationException.class)
    public ResponseEntity<Map<String, Object>> handleUnauthorized(AuthenticationException ex) {
        return build(HttpStatus.UNAUTHORIZED, "Authentication is required.");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, Object>> handleBadRequest(
            IllegalArgumentException ex
    ) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<Map<String, Object>> handleConflict(
            IllegalStateException ex
    ) {
        return build(HttpStatus.CONFLICT, ex.getMessage());
    }

    @ExceptionHandler(org.springframework.dao.DataAccessException.class)
    public ResponseEntity<Map<String,Object>> databaseError(org.springframework.dao.DataAccessException ex) { return build(HttpStatus.CONFLICT, "The database operation could not be completed."); }

    @ExceptionHandler(RuntimeException.class)
    public ResponseEntity<Map<String, Object>> handleRuntime(
            RuntimeException ex
    ) {
        return build(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Map<String, Object>> handleUnexpected(
            Exception ex
    ) {
        return build(
                HttpStatus.INTERNAL_SERVER_ERROR,
                "Something went wrong while processing your request. Please try again."
        );
    }

    private ResponseEntity<Map<String, Object>> build(
            HttpStatus status,
            String message
    ) {
        Map<String, Object> body = new LinkedHashMap<>();

        body.put("timestamp", LocalDateTime.now());
        body.put("status", status.value());
        body.put("error", status.getReasonPhrase());

        body.put(
                "message",
                (message == null || message.isBlank())
                        ? status.getReasonPhrase()
                        : message
        );

        return ResponseEntity.status(status).body(body);
    }
}
