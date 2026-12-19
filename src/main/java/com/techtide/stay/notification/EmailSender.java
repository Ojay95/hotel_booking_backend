package com.techtide.stay.notification;

/** Transport for outgoing email. Implementations throw on failure. */
public interface EmailSender {
    /**
     * Sends one plain-text email.
     *
     * @param to      recipient address
     * @param subject subject line
     * @param body    plain-text body
     */
    void send(String to, String subject, String body);
}
