package com.techtide.stay.booking;

import java.sql.Timestamp;
import java.time.Clock;
import java.util.List;
import java.util.UUID;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Releases inventory held by checkouts that were never paid. */
@Component
public class HoldExpiryJob {
    private static final Logger log = LoggerFactory.getLogger(HoldExpiryJob.class);
    private final JdbcTemplate jdbc;
    private final BookingService bookings;
    private final Clock clock;

    /**
     * @param jdbc     JDBC access for finding candidates
     * @param bookings booking state machine
     * @param clock    time source
     */
    public HoldExpiryJob(JdbcTemplate jdbc, BookingService bookings, Clock clock) {
        this.jdbc = jdbc;
        this.bookings = bookings;
        this.clock = clock;
    }

    /**
     * Runs every minute on one instance only. Each booking is expired in its own transaction,
     * so one failure does not hold up the rest.
     */
    @Scheduled(cron = "0 * * * * *")
    @SchedulerLock(name = "holdExpiry", lockAtMostFor = "PT5M")
    public void run() {
        List<UUID> due = jdbc.queryForList(
                "SELECT id FROM bookings WHERE status = 'PENDING_PAYMENT' AND hold_expires_at <= ? ORDER BY hold_expires_at LIMIT 500",
                UUID.class, Timestamp.from(clock.instant()));
        for (UUID id : due) {
            try {
                bookings.expireHold(id);
            } catch (RuntimeException e) {
                log.error("Failed to expire hold {}", id, e);
            }
        }
    }
}
