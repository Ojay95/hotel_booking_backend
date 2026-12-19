package com.techtide.stay.payment;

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

/** One payment attempt against a booking. Maps the {@code payments} table. */
@Entity
@Table(name = "payments")
public class Payment {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "hotel_id")
    private UUID hotelId;

    @Column(name = "booking_id")
    private UUID bookingId;

    @Column(name = "provider")
    @Enumerated(EnumType.STRING)
    private PaymentProvider provider;

    @Column(name = "provider_reference")
    private String providerReference;

    @Column(name = "amount_minor")
    private long amountMinor;

    @Column(name = "currency", length = 3)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String currency;

    @Column(name = "status")
    @Enumerated(EnumType.STRING)
    private PaymentState status;

    @Column(name = "raw_payload")
    @JdbcTypeCode(SqlTypes.JSON)
    private Map<String,Object> rawPayload;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** @return the id */
    public UUID getId() { return id; }

    /** @return the hotel id */
    public UUID getHotelId() { return hotelId; }

    /** @param hotelId the hotel id to set */
    public void setHotelId(UUID hotelId) { this.hotelId = hotelId; }

    /** @return the booking id */
    public UUID getBookingId() { return bookingId; }

    /** @param bookingId the booking id to set */
    public void setBookingId(UUID bookingId) { this.bookingId = bookingId; }

    /** @return the provider */
    public PaymentProvider getProvider() { return provider; }

    /** @param provider the provider to set */
    public void setProvider(PaymentProvider provider) { this.provider = provider; }

    /** @return the provider reference */
    public String getProviderReference() { return providerReference; }

    /** @param providerReference the provider reference to set */
    public void setProviderReference(String providerReference) { this.providerReference = providerReference; }

    /** @return the amount minor */
    public long getAmountMinor() { return amountMinor; }

    /** @param amountMinor the amount minor to set */
    public void setAmountMinor(long amountMinor) { this.amountMinor = amountMinor; }

    /** @return the currency */
    public String getCurrency() { return currency; }

    /** @param currency the currency to set */
    public void setCurrency(String currency) { this.currency = currency; }

    /** @return the status */
    public PaymentState getStatus() { return status; }

    /** @param status the status to set */
    public void setStatus(PaymentState status) { this.status = status; }

    /** @return the raw payload */
    public Map<String,Object> getRawPayload() { return rawPayload; }

    /** @param rawPayload the raw payload to set */
    public void setRawPayload(Map<String,Object> rawPayload) { this.rawPayload = rawPayload; }

    /** @return the created at */
    public Instant getCreatedAt() { return createdAt; }

    /** @return the updated at */
    public Instant getUpdatedAt() { return updatedAt; }
}
