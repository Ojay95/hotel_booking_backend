package com.techtide.stay;

import static org.assertj.core.api.Assertions.assertThat;

import com.techtide.stay.booking.BookingDtos.HoldResponse;
import com.techtide.stay.booking.BookingService;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Verifies that abandoned checkouts give their rooms back. */
class HoldExpirationIntegrationTest extends IntegrationTestBase {
    @Autowired private BookingService bookings;

    /** An expired hold becomes EXPIRED, held_count returns to 0 on every night, and the room is sellable again. */
    @Test
    void expiredHoldReleasesInventory() {
        LocalDate from = LocalDate.now(ZoneOffset.UTC).plusDays(10);
        HoldResponse hold = bookings.hold(hotel, holdRequest(from, from.plusDays(2)));
        assertThat(counter("held_count", from)).isEqualTo(1);
        assertThat(counter("held_count", from.plusDays(1))).isEqualTo(1);
        assertThat(counter("held_count", from.plusDays(2))).as("check-out morning is not consumed").isZero();

        UUID id = jdbc.queryForObject("SELECT id FROM bookings WHERE booking_reference = ?", UUID.class, hold.bookingReference());
        jdbc.update("UPDATE bookings SET hold_expires_at = now() - interval '1 minute' WHERE id = ?", id);
        bookings.expireHold(id);

        assertThat(jdbc.queryForObject("SELECT status FROM bookings WHERE id = ?", String.class, id)).isEqualTo("EXPIRED");
        assertThat(counter("held_count", from)).isZero();
        assertThat(counter("held_count", from.plusDays(1))).isZero();

        // Running it again changes nothing, and another guest can now take the room.
        assertThat(bookings.expireHold(id)).isFalse();
        bookings.hold(hotel, holdRequest(from, from.plusDays(2)));
        assertThat(counter("held_count", from)).isEqualTo(1);
    }
}
