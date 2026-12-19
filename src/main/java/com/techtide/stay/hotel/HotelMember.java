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

/** Links a user to a hotel with a role. Maps the {@code hotel_members} table. */
@Entity
@Table(name = "hotel_members")
public class HotelMember {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "hotel_id")
    private UUID hotelId;

    @Column(name = "user_id")
    private UUID userId;

    @Column(name = "role")
    @Enumerated(EnumType.STRING)
    private MemberRole role;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** @return the id */
    public UUID getId() { return id; }

    /** @return the hotel id */
    public UUID getHotelId() { return hotelId; }

    /** @param hotelId the hotel id to set */
    public void setHotelId(UUID hotelId) { this.hotelId = hotelId; }

    /** @return the user id */
    public UUID getUserId() { return userId; }

    /** @param userId the user id to set */
    public void setUserId(UUID userId) { this.userId = userId; }

    /** @return the role */
    public MemberRole getRole() { return role; }

    /** @param role the role to set */
    public void setRole(MemberRole role) { this.role = role; }

    /** @return the created at */
    public Instant getCreatedAt() { return createdAt; }
}
