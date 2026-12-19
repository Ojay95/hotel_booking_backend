package com.techtide.stay.hotel;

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

/** A dated price, minimum-stay or stop-sell rule. Maps the {@code rate_rules} table. */
@Entity
@Table(name = "rate_rules")
public class RateRule {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "hotel_id")
    private UUID hotelId;

    @Column(name = "room_type_id")
    private UUID roomTypeId;

    @Column(name = "name")
    private String name;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "end_date")
    private LocalDate endDate;

    @Column(name = "days_of_week")
    @JdbcTypeCode(SqlTypes.ARRAY)
    private Short[] daysOfWeek;

    @Column(name = "override_rate_minor")
    private Long overrideRateMinor;

    @Column(name = "min_nights")
    private int minNights = 1;

    @Column(name = "is_closed")
    private boolean isClosed;

    @Column(name = "priority")
    private int priority;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** @return the id */
    public UUID getId() { return id; }

    /** @return the hotel id */
    public UUID getHotelId() { return hotelId; }

    /** @param hotelId the hotel id to set */
    public void setHotelId(UUID hotelId) { this.hotelId = hotelId; }

    /** @return the room type id */
    public UUID getRoomTypeId() { return roomTypeId; }

    /** @param roomTypeId the room type id to set */
    public void setRoomTypeId(UUID roomTypeId) { this.roomTypeId = roomTypeId; }

    /** @return the name */
    public String getName() { return name; }

    /** @param name the name to set */
    public void setName(String name) { this.name = name; }

    /** @return the start date */
    public LocalDate getStartDate() { return startDate; }

    /** @param startDate the start date to set */
    public void setStartDate(LocalDate startDate) { this.startDate = startDate; }

    /** @return the end date */
    public LocalDate getEndDate() { return endDate; }

    /** @param endDate the end date to set */
    public void setEndDate(LocalDate endDate) { this.endDate = endDate; }

    /** @return the days of week */
    public Short[] getDaysOfWeek() { return daysOfWeek; }

    /** @param daysOfWeek the days of week to set */
    public void setDaysOfWeek(Short[] daysOfWeek) { this.daysOfWeek = daysOfWeek; }

    /** @return the override rate minor */
    public Long getOverrideRateMinor() { return overrideRateMinor; }

    /** @param overrideRateMinor the override rate minor to set */
    public void setOverrideRateMinor(Long overrideRateMinor) { this.overrideRateMinor = overrideRateMinor; }

    /** @return the min nights */
    public int getMinNights() { return minNights; }

    /** @param minNights the min nights to set */
    public void setMinNights(int minNights) { this.minNights = minNights; }

    /** @return the is closed */
    public boolean isClosed() { return isClosed; }

    /** @param isClosed the is closed to set */
    public void setClosed(boolean isClosed) { this.isClosed = isClosed; }

    /** @return the priority */
    public int getPriority() { return priority; }

    /** @param priority the priority to set */
    public void setPriority(int priority) { this.priority = priority; }

    /** @return the created at */
    public Instant getCreatedAt() { return createdAt; }
}
