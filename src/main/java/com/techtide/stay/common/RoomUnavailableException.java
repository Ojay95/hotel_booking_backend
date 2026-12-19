package com.techtide.stay.common;

import org.springframework.http.HttpStatus;

/** Thrown when a night is sold out, blocked or under a stop-sell rule. Always rendered as 409 Conflict. */
public class RoomUnavailableException extends ApiException {
    /** @param message description of which room or night is unavailable */
    public RoomUnavailableException(String message) {
        super(HttpStatus.CONFLICT, message);
    }
}
