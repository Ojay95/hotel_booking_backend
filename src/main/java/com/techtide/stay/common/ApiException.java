package com.techtide.stay.common;

import org.springframework.http.HttpStatus;

/** Base class for expected failures that map to a specific HTTP status. */
public class ApiException extends RuntimeException {
    private final HttpStatus status;

    /**
     * @param status  HTTP status to return
     * @param message message that is safe to show to API clients
     */
    public ApiException(HttpStatus status, String message) {
        super(message);
        this.status = status;
    }

    /** @return the HTTP status this failure maps to */
    public HttpStatus getStatus() { return status; }

    /**
     * @param message client-safe message
     * @return a 400 Bad Request failure
     */
    public static ApiException badRequest(String message) { return new ApiException(HttpStatus.BAD_REQUEST, message); }

    /**
     * @param what name of the missing resource
     * @return a 404 Not Found failure
     */
    public static ApiException notFound(String what) { return new ApiException(HttpStatus.NOT_FOUND, what + " not found"); }

    /**
     * @param message client-safe message
     * @return a 409 Conflict failure
     */
    public static ApiException conflict(String message) { return new ApiException(HttpStatus.CONFLICT, message); }
}
