package edu.gtu.sptm.common.error;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/** Turns every exception into an {@link ApiError}; never leaks stack traces or user content (NFR-15). */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    ResponseEntity<ApiError> handleApi(ApiException ex, HttpServletRequest req) {
        return build(ex.code(), ex.getMessage(), req, ex.fieldErrors());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> handleBeanValidation(MethodArgumentNotValidException ex, HttpServletRequest req) {
        Map<String, String> fields = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors()
                .forEach(fe -> fields.putIfAbsent(fe.getField(), fe.getDefaultMessage()));
        return build(ErrorCode.VALIDATION_FAILED, "Some fields are missing or invalid", req, fields);
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiError> handleUnreadable(Exception ex, HttpServletRequest req) {
        return build(ErrorCode.VALIDATION_FAILED, "Malformed request", req, Map.of());
    }

    /** Spring MVC's own errors (unknown URL, wrong method, ...) keep their HTTP status. */
    @ExceptionHandler({NoResourceFoundException.class, HttpRequestMethodNotSupportedException.class,
            HttpMediaTypeNotSupportedException.class, MissingServletRequestParameterException.class,
            MissingRequestHeaderException.class})
    ResponseEntity<ApiError> handleMvc(Exception ex, HttpServletRequest req) {
        int status = ((ErrorResponse) ex).getStatusCode().value();
        ErrorCode code = status == 404 ? ErrorCode.NOT_FOUND : ErrorCode.VALIDATION_FAILED;
        ApiError body = new ApiError(java.time.Instant.now(), status, code, ex.getMessage(), req.getRequestURI(), Map.of());
        return ResponseEntity.status(status).body(body);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    ResponseEntity<ApiError> handleIllegalArgument(IllegalArgumentException ex, HttpServletRequest req) {
        // Domain objects guard their invariants with IllegalArgumentException.
        return build(ErrorCode.BUSINESS_RULE, ex.getMessage(), req, Map.of());
    }

    @ExceptionHandler(IllegalStateException.class)
    ResponseEntity<ApiError> handleIllegalState(IllegalStateException ex, HttpServletRequest req) {
        return build(ErrorCode.CONFLICT, ex.getMessage(), req, Map.of());
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    ResponseEntity<ApiError> handleOptimisticLock(ObjectOptimisticLockingFailureException ex, HttpServletRequest req) {
        return build(ErrorCode.CONFLICT, "The item was changed on another device; reload and try again", req, Map.of());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ResponseEntity<ApiError> handleIntegrity(DataIntegrityViolationException ex, HttpServletRequest req) {
        log.warn("Integrity violation on {}: {}", req.getRequestURI(), ex.getMostSpecificCause().getMessage());
        return build(ErrorCode.CONFLICT, "The request violates a data rule", req, Map.of());
    }

    /** Two transactions of the same User blocked each other; PostgreSQL cancelled one. */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    ResponseEntity<ApiError> handleLockFailure(PessimisticLockingFailureException ex, HttpServletRequest req) {
        return build(ErrorCode.CONFLICT, "Another change was being saved at the same time; try again", req, Map.of());
    }

    @ExceptionHandler({DataAccessResourceFailureException.class, CannotCreateTransactionException.class})
    ResponseEntity<ApiError> handleDatabaseDown(Exception ex, HttpServletRequest req) {
        log.error("Database unavailable on {}: {}", req.getRequestURI(), ex.getClass().getSimpleName());
        return build(ErrorCode.SERVICE_UNAVAILABLE, "The service is temporarily unavailable; try again later",
                req, Map.of());
    }

    /** The client closed an event stream; there is nobody left to answer. */
    @ExceptionHandler(AsyncRequestNotUsableException.class)
    void handleClientGone(AsyncRequestNotUsableException ex) {
        log.debug("Client disconnected");
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> handleUnexpected(Exception ex, HttpServletRequest req) {
        if (isConnectionLost(ex)) {
            return handleDatabaseDown(ex, req);
        }
        log.error("Unexpected error on {}", req.getRequestURI(), ex);
        return build(ErrorCode.INTERNAL, "Unexpected server error", req, Map.of());
    }

    /**
     * When the connection breaks in the middle of a transaction, Spring reports the failed rollback instead of the
     * reason, so the cause has to be examined: SQLState 08 = connection, 57P = server shutting down.
     */
    static boolean isConnectionLost(Throwable ex) {
        for (Throwable t = ex; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql) {
                String state = sql.getSQLState();
                if (state == null ? "Connection is closed".equals(sql.getMessage())   // HikariCP
                        : state.startsWith("08") || state.startsWith("57P")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static ResponseEntity<ApiError> build(ErrorCode code, String message, HttpServletRequest req,
                                                  Map<String, String> fields) {
        return ResponseEntity.status(code.status()).body(ApiError.of(code, message, req.getRequestURI(), fields));
    }
}
