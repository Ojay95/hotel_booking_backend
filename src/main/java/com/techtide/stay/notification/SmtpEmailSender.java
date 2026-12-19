package com.techtide.stay.notification;

import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;

/** Sends email over SMTP. Used when no Resend key is configured, and as the fallback when Resend fails. */
public class SmtpEmailSender implements EmailSender {
    private final JavaMailSender mail;
    private final String from;

    /**
     * @param mail Spring's configured mail sender
     * @param from sender address
     */
    public SmtpEmailSender(JavaMailSender mail, String from) {
        this.mail = mail;
        this.from = from;
    }

    /**
     * Sends the message over SMTP.
     *
     * @param to      recipient address
     * @param subject subject line
     * @param body    plain-text body
     */
    @Override
    public void send(String to, String subject, String body) {
        SimpleMailMessage m = new SimpleMailMessage();
        m.setFrom(from);
        m.setTo(to);
        m.setSubject(subject);
        m.setText(body);
        mail.send(m);
    }
}
