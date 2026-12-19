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

/** One physical room. Maps the {@code room_units} table. */
@Entity
@Table(name = "room_units")
public class RoomUnit {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "hotel_id")
    private UUID hotelId;

    @Column(name = "room_type_id")
    private UUID roomTypeId;

    @Column(name = "unit_code")
    private String unitCode;

    @Column(name = "floor")
    private String floor;

    @Column(name = "status")
    @Enumerated(EnumType.STRING)
    private UnitStatus status = UnitStatus.AVAILABLE;

    @Column(name = "ical_export_token")
    private UUID icalExportToken;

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

    /** @return the unit code */
    public String getUnitCode() { return unitCode; }

    /** @param unitCode the unit code to set */
    public void setUnitCode(String unitCode) { this.unitCode = unitCode; }

    /** @return the floor */
    public String getFloor() { return floor; }

    /** @param floor the floor to set */
    public void setFloor(String floor) { this.floor = floor; }

    /** @return the status */
    public UnitStatus getStatus() { return status; }

    /** @param status the status to set */
    public void setStatus(UnitStatus status) { this.status = status; }

    /** @return the ical export token */
    public UUID getIcalExportToken() { return icalExportToken; }

    /** @param icalExportToken the ical export token to set */
    public void setIcalExportToken(UUID icalExportToken) { this.icalExportToken = icalExportToken; }

    /** @return the created at */
    public Instant getCreatedAt() { return createdAt; }
}
