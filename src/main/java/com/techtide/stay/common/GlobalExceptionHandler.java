package com.techtide.stay.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Converts exceptions from every controller into RFC 7807 problem responses. */
@RestControllerAdvice
public class GlobalExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    /**
     * Renders expected domain failures with their own status code.
     *
     * @param e the domain failure
     * @return problem body carrying the failure's status and message
     */
    @ExceptionHandler(ApiException.class)
    public ProblemDetail handleApi(ApiException e) {
        return ProblemDetail.forStatusAndDetail(e.getStatus(), e.getMessage());
    }

    /**
     * Renders bean-validation failures, listing each invalid field.
     *
     * @param e the validation failure
     * @return a 400 problem body
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ProblemDetail handleValidation(MethodArgumentNotValidException e) {
        StringBuilder sb = new StringBuilder();
        e.getBindingResult().getFieldErrors()
                .forEach(f -> sb.append(f.getField()).append(' ').append(f.getDefaultMessage()).append("; "));
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, sb.toString());
    }

    /**
     * Renders unparsable JSON, bad parameter types and missing inputs as 400.
     *
     * @param e the framework exception
     * @return a 400 problem body
     */
    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            MissingServletRequestParameterException.class, MissingRequestHeaderException.class})
    public ProblemDetail handleMalformed(Exception e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, "Malformed request or missing parameter");
    }

    /**
     * Renders a wrong HTTP verb as 405.
     *
     * @param e the framework exception
     * @return a 405 problem body
     */
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ProblemDetail handleMethod(HttpRequestMethodNotSupportedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.METHOD_NOT_ALLOWED, "Method not allowed");
    }

    /**
     * Renders unique, foreign-key and check-constraint violations as 409.
     * This is also the last line of defence behind {@code chk_no_overbooking}.
     *
     * @param e the persistence failure
     * @return a 409 problem body
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    public ProblemDetail handleIntegrity(DataIntegrityViolationException e) {
        log.warn("Data integrity violation: {}", e.getMostSpecificCause().getMessage());
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "The change conflicts with existing data (duplicate value, record in use, or no inventory left)");
    }

    /**
     * Renders a request for a file or route that does not exist as 404, not as a server error.
     *
     * @param e the framework exception
     * @return a 404 problem body
     */
    @ExceptionHandler(NoResourceFoundException.class)
    public ProblemDetail handleNotFound(NoResourceFoundException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "Not found");
    }

    /**
     * Catch-all so stack traces are logged but never leaked to clients.
     *
     * @param e the unexpected failure
     * @return a 500 problem body
     */
    @ExceptionHandler(Exception.class)
    public ProblemDetail handleUnexpected(Exception e) {
        log.error("Unhandled exception", e);
        return ProblemDetail.forStatusAndDetail(HttpStatus.INTERNAL_SERVER_ERROR, "Unexpected server error");
    }
}
