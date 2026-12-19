package com.techtide.stay.notification;

import java.util.UUID;

/**
 * An email to be sent once the current database transaction has committed.
 *
 * @param hotelId hotel the email relates to
 * @param to      recipient address
 * @param subject subject line
 * @param body    plain-text body
 */
public record NotificationRequest(UUID hotelId, String to, String subject, String body) {}
