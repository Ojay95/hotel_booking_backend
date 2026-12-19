package com.techtide.stay.booking;

import com.techtide.stay.booking.*;
import com.techtide.stay.channel.*;
import com.techtide.stay.hotel.*;
import com.techtide.stay.payment.*;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import jakarta.persistence.Table;
import org.hibernate.annotations.*;
import org.hibernate.type.SqlTypes;

/** The price of one night of one booking. Maps the {@code booking_nights} table. */
@Entity
@Table(name = "booking_nights")
public class BookingNight {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "booking_id")
    private UUID bookingId;

    @Column(name = "hotel_id")
    private UUID hotelId;

    @Column(name = "room_type_id")
    private UUID roomTypeId;

    @Column(name = "stay_date")
    private LocalDate stayDate;

    @Column(name = "rooms_count")
    private int roomsCount = 1;

    @Column(name = "nightly_rate_minor")
    private long nightlyRateMinor;

    /** @return the id */
    public UUID getId() { return id; }

    /** @return the booking id */
    public UUID getBookingId() { return bookingId; }

    /** @param bookingId the booking id to set */
    public void setBookingId(UUID bookingId) { this.bookingId = bookingId; }

    /** @return the hotel id */
    public UUID getHotelId() { return hotelId; }

    /** @param hotelId the hotel id to set */
    public void setHotelId(UUID hotelId) { this.hotelId = hotelId; }

    /** @return the room type id */
    public UUID getRoomTypeId() { return roomTypeId; }

    /** @param roomTypeId the room type id to set */
    public void setRoomTypeId(UUID roomTypeId) { this.roomTypeId = roomTypeId; }

    /** @return the stay date */
    public LocalDate getStayDate() { return stayDate; }

    /** @param stayDate the stay date to set */
    public void setStayDate(LocalDate stayDate) { this.stayDate = stayDate; }

    /** @return the rooms count */
    public int getRoomsCount() { return roomsCount; }

    /** @param roomsCount the rooms count to set */
    public void setRoomsCount(int roomsCount) { this.roomsCount = roomsCount; }

    /** @return the nightly rate minor */
    public long getNightlyRateMinor() { return nightlyRateMinor; }

    /** @param nightlyRateMinor the nightly rate minor to set */
    public void setNightlyRateMinor(long nightlyRateMinor) { this.nightlyRateMinor = nightlyRateMinor; }
}
