package com.techtide.stay.notification;

import com.techtide.stay.booking.Booking;
import com.techtide.stay.hotel.Hotel;
import com.techtide.stay.hotel.HotelRepository;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.transaction.event.TransactionalEventListener;

/** Queues guest and hotel emails, delivers them after commit, and records each attempt in {@code email_logs}. */
@Service
public class NotificationService {
    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);
    private final ApplicationEventPublisher events;
    private final HotelRepository hotels;
    private final JdbcTemplate jdbc;
    private final EmailSender primary;
    private final EmailSender fallback;

    /**
     * @param events    event publisher
     * @param hotels    hotel data access
     * @param jdbc      JDBC access for the email log
     * @param mail      Spring's SMTP sender
     * @param resendKey Resend API key; blank means SMTP only
     * @param from      sender address
     */
    public NotificationService(ApplicationEventPublisher events, HotelRepository hotels, JdbcTemplate jdbc,
                               JavaMailSender mail, @Value("${app.email.resend-api-key}") String resendKey,
                               @Value("${app.email.from}") String from) {
        this.events = events;
        this.hotels = hotels;
        this.jdbc = jdbc;
        EmailSender smtp = new SmtpEmailSender(mail, from);
        this.primary = resendKey.isBlank() ? smtp : new ResendEmailSender(resendKey, from);
        this.fallback = resendKey.isBlank() ? null : smtp;
    }

    /**
     * Queues the confirmation email for the guest.
     *
     * @param b the booking that was just confirmed
     */
    public void bookingConfirmed(Booking b) {
        events.publishEvent(new NotificationRequest(b.getHotelId(), b.getGuestEmail(),
                "Booking confirmed: " + b.getBookingReference(),
                "Dear " + b.getGuestName() + ",\n\nYour stay from " + b.getCheckInDate() + " to " + b.getCheckOutDate()
                        + " is confirmed.\nReference: " + b.getBookingReference()));
    }

    /**
     * Queues an operational alert to the hotel's contact address.
     *
     * @param hotelId hotel to alert
     * @param code    short alert code, e.g. {@code OTA_CONFLICT}
     * @param detail  human-readable explanation
     */
    public void alertHotel(UUID hotelId, String code, String detail) {
        log.warn("{} hotel={} {}", code, hotelId, detail);
        hotels.findById(hotelId).map(Hotel::getContactEmail).ifPresent(to ->
                events.publishEvent(new NotificationRequest(hotelId, to, "[" + code + "] Action may be needed", detail)));
    }

    /**
     * Delivers a queued email on a background thread, only after the originating transaction commits.
     *
     * @param request the queued email
     */
    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void deliver(NotificationRequest request) {
        String error = null;
        try {
            primary.send(request.to(), request.subject(), request.body());
        } catch (RuntimeException first) {
            error = first.toString();
            if (fallback != null) {
                try {
                    fallback.send(request.to(), request.subject(), request.body());
                    error = null;
                } catch (RuntimeException second) {
                    error += " | fallback: " + second;
                }
            }
        }
        jdbc.update("""
                INSERT INTO email_logs (id, hotel_id, recipient, subject, status, error, created_at)
                VALUES (gen_random_uuid(), ?, ?, ?, ?, ?, now())
                """, request.hotelId(), request.to(), request.subject(), error == null ? "SENT" : "FAILED", error);
    }
}
