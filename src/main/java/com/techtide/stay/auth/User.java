package com.techtide.stay.auth;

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

/** A platform login. Maps the {@code users} table. */
@Entity
@Table(name = "users")
public class User {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "email")
    private String email;

    @Column(name = "password_hash")
    private String passwordHash;

    @Column(name = "full_name")
    private String fullName;

    @Column(name = "is_active")
    private boolean isActive = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** @return the id */
    public UUID getId() { return id; }

    /** @return the email */
    public String getEmail() { return email; }

    /** @param email the email to set */
    public void setEmail(String email) { this.email = email; }

    /** @return the password hash */
    public String getPasswordHash() { return passwordHash; }

    /** @param passwordHash the password hash to set */
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }

    /** @return the full name */
    public String getFullName() { return fullName; }

    /** @param fullName the full name to set */
    public void setFullName(String fullName) { this.fullName = fullName; }

    /** @return the is active */
    public boolean isActive() { return isActive; }

    /** @param isActive the is active to set */
    public void setActive(boolean isActive) { this.isActive = isActive; }

    /** @return the created at */
    public Instant getCreatedAt() { return createdAt; }
}
