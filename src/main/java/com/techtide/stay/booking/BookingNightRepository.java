package com.techtide.stay.booking;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/** Data access for {@link BookingNight}. */
public interface BookingNightRepository extends JpaRepository<BookingNight, UUID> {
    /**
     * Removes the nightly breakdown of a booking (used when a channel modifies a reservation).
     *
     * @param bookingId booking id
     */
    @Modifying
    @Query("delete from BookingNight n where n.bookingId = :bookingId")
    void deleteByBookingId(UUID bookingId);
}
