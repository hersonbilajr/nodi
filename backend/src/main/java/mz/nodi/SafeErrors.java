package mz.nodi;

import org.slf4j.LoggerFactory;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;
import org.springframework.security.access.AccessDeniedException;

@RestControllerAdvice
class SafeErrors extends ResponseEntityExceptionHandler {
    @ExceptionHandler(AccessDeniedException.class)
    ResponseEntity<Void> denied() { return ResponseEntity.status(403).build(); }

    @ExceptionHandler(Exception.class)
    ResponseEntity<Void> unexpected(Exception error) {
        // Database diagnostics and parsing errors can include personal data.
        LoggerFactory.getLogger(SafeErrors.class).error("Request failed [{}]",error.getClass().getSimpleName());
        return ResponseEntity.internalServerError().build();
    }
}
