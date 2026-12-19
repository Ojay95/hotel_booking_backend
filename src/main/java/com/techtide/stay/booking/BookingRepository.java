package com.techtide.stay.booking;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

/** Data access for {@link Booking}. State changes must load the row with one of the locking finders. */
public interface BookingRepository extends JpaRepository<Booking, UUID>, JpaSpecificationExecutor<Booking> {
    /**
     * @param id booking id
     * @return the booking, row-locked until the current transaction ends
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select b from Booking b where b.id = :id")
    Optional<Booking> findByIdForUpdate(UUID id);

    /**
     * @param reference public booking reference
     * @return the booking, without locking
     */
    Optional<Booking> findByBookingReference(String reference);

    /**
     * @param hotelId  owning hotel
     * @param source   originating channel
     * @param external reservation id on that channel
     * @return the matching booking, if it was already imported
     */
    Optional<Booking> findByHotelIdAndSourceAndExternalReservationId(UUID hotelId, BookingSource source, String external);
}
