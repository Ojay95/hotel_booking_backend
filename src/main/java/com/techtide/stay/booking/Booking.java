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

/** A reservation from any source. Maps the {@code bookings} table. */
@Entity
@Table(name = "bookings")
public class Booking {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "hotel_id")
    private UUID hotelId;

    @Column(name = "room_type_id")
    private UUID roomTypeId;

    @Column(name = "room_unit_id")
    private UUID roomUnitId;

    @Column(name = "booking_reference")
    private String bookingReference;

    @Column(name = "guest_token_hash")
    private String guestTokenHash;

    @Column(name = "source")
    @Enumerated(EnumType.STRING)
    private BookingSource source;

    @Column(name = "external_reservation_id")
    private String externalReservationId;

    @Column(name = "status")
    @Enumerated(EnumType.STRING)
    private BookingStatus status;

    @Column(name = "check_in_date")
    private LocalDate checkInDate;

    @Column(name = "check_out_date")
    private LocalDate checkOutDate;

    @Column(name = "nights")
    private int nights;

    @Column(name = "rooms_count")
    private int roomsCount = 1;

    @Column(name = "adults")
    private int adults = 1;

    @Column(name = "children")
    private int children;

    @Column(name = "guest_name")
    private String guestName;

    @Column(name = "guest_email")
    private String guestEmail;

    @Column(name = "guest_phone")
    private String guestPhone;

    @Column(name = "guest_country")
    private String guestCountry;

    @Column(name = "special_requests")
    private String specialRequests;

    @Column(name = "currency", length = 3)
    @JdbcTypeCode(SqlTypes.CHAR)
    private String currency;

    @Column(name = "subtotal_minor")
    private long subtotalMinor;

    @Column(name = "tax_minor")
    private long taxMinor;

    @Column(name = "total_minor")
    private long totalMinor;

    @Column(name = "deposit_due_minor")
    private long depositDueMinor;

    @Column(name = "amount_paid_minor")
    private long amountPaidMinor;

    @Column(name = "payment_status")
    @Enumerated(EnumType.STRING)
    private PaymentStatus paymentStatus = PaymentStatus.UNPAID;

    @Column(name = "hold_expires_at")
    private Instant holdExpiresAt;

    @Column(name = "confirmed_at")
    private Instant confirmedAt;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @Column(name = "cancellation_reason")
    private String cancellationReason;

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

    /** @return the room type id */
    public UUID getRoomTypeId() { return roomTypeId; }

    /** @param roomTypeId the room type id to set */
    public void setRoomTypeId(UUID roomTypeId) { this.roomTypeId = roomTypeId; }

    /** @return the room unit id */
    public UUID getRoomUnitId() { return roomUnitId; }

    /** @param roomUnitId the room unit id to set */
    public void setRoomUnitId(UUID roomUnitId) { this.roomUnitId = roomUnitId; }

    /** @return the booking reference */
    public String getBookingReference() { return bookingReference; }

    /** @param bookingReference the booking reference to set */
    public void setBookingReference(String bookingReference) { this.bookingReference = bookingReference; }

    /** @return the guest token hash */
    public String getGuestTokenHash() { return guestTokenHash; }

    /** @param guestTokenHash the guest token hash to set */
    public void setGuestTokenHash(String guestTokenHash) { this.guestTokenHash = guestTokenHash; }

    /** @return the source */
    public BookingSource getSource() { return source; }

    /** @param source the source to set */
    public void setSource(BookingSource source) { this.source = source; }

    /** @return the external reservation id */
    public String getExternalReservationId() { return externalReservationId; }

    /** @param externalReservationId the external reservation id to set */
    public void setExternalReservationId(String externalReservationId) { this.externalReservationId = externalReservationId; }

    /** @return the status */
    public BookingStatus getStatus() { return status; }

    /** @param status the status to set */
    public void setStatus(BookingStatus status) { this.status = status; }

    /** @return the check in date */
    public LocalDate getCheckInDate() { return checkInDate; }

    /** @param checkInDate the check in date to set */
    public void setCheckInDate(LocalDate checkInDate) { this.checkInDate = checkInDate; }

    /** @return the check out date */
    public LocalDate getCheckOutDate() { return checkOutDate; }

    /** @param checkOutDate the check out date to set */
    public void setCheckOutDate(LocalDate checkOutDate) { this.checkOutDate = checkOutDate; }

    /** @return the nights */
    public int getNights() { return nights; }

    /** @param nights the nights to set */
    public void setNights(int nights) { this.nights = nights; }

    /** @return the rooms count */
    public int getRoomsCount() { return roomsCount; }

    /** @param roomsCount the rooms count to set */
    public void setRoomsCount(int roomsCount) { this.roomsCount = roomsCount; }

    /** @return the adults */
    public int getAdults() { return adults; }

    /** @param adults the adults to set */
    public void setAdults(int adults) { this.adults = adults; }

    /** @return the children */
    public int getChildren() { return children; }

    /** @param children the children to set */
    public void setChildren(int children) { this.children = children; }

    /** @return the guest name */
    public String getGuestName() { return guestName; }

    /** @param guestName the guest name to set */
    public void setGuestName(String guestName) { this.guestName = guestName; }

    /** @return the guest email */
    public String getGuestEmail() { return guestEmail; }

    /** @param guestEmail the guest email to set */
    public void setGuestEmail(String guestEmail) { this.guestEmail = guestEmail; }

    /** @return the guest phone */
    public String getGuestPhone() { return guestPhone; }

    /** @param guestPhone the guest phone to set */
    public void setGuestPhone(String guestPhone) { this.guestPhone = guestPhone; }

    /** @return the guest country */
    public String getGuestCountry() { return guestCountry; }

    /** @param guestCountry the guest country to set */
    public void setGuestCountry(String guestCountry) { this.guestCountry = guestCountry; }

    /** @return the special requests */
    public String getSpecialRequests() { return specialRequests; }

    /** @param specialRequests the special requests to set */
    public void setSpecialRequests(String specialRequests) { this.specialRequests = specialRequests; }

    /** @return the currency */
    public String getCurrency() { return currency; }

    /** @param currency the currency to set */
    public void setCurrency(String currency) { this.currency = currency; }

    /** @return the subtotal minor */
    public long getSubtotalMinor() { return subtotalMinor; }

    /** @param subtotalMinor the subtotal minor to set */
    public void setSubtotalMinor(long subtotalMinor) { this.subtotalMinor = subtotalMinor; }

    /** @return the tax minor */
    public long getTaxMinor() { return taxMinor; }

    /** @param taxMinor the tax minor to set */
    public void setTaxMinor(long taxMinor) { this.taxMinor = taxMinor; }

    /** @return the total minor */
    public long getTotalMinor() { return totalMinor; }

    /** @param totalMinor the total minor to set */
    public void setTotalMinor(long totalMinor) { this.totalMinor = totalMinor; }

    /** @return the deposit due minor */
    public long getDepositDueMinor() { return depositDueMinor; }

    /** @param depositDueMinor the deposit due minor to set */
    public void setDepositDueMinor(long depositDueMinor) { this.depositDueMinor = depositDueMinor; }

    /** @return the amount paid minor */
    public long getAmountPaidMinor() { return amountPaidMinor; }

    /** @param amountPaidMinor the amount paid minor to set */
    public void setAmountPaidMinor(long amountPaidMinor) { this.amountPaidMinor = amountPaidMinor; }

    /** @return the payment status */
    public PaymentStatus getPaymentStatus() { return paymentStatus; }

    /** @param paymentStatus the payment status to set */
    public void setPaymentStatus(PaymentStatus paymentStatus) { this.paymentStatus = paymentStatus; }

    /** @return the hold expires at */
    public Instant getHoldExpiresAt() { return holdExpiresAt; }

    /** @param holdExpiresAt the hold expires at to set */
    public void setHoldExpiresAt(Instant holdExpiresAt) { this.holdExpiresAt = holdExpiresAt; }

    /** @return the confirmed at */
    public Instant getConfirmedAt() { return confirmedAt; }

    /** @param confirmedAt the confirmed at to set */
    public void setConfirmedAt(Instant confirmedAt) { this.confirmedAt = confirmedAt; }

    /** @return the cancelled at */
    public Instant getCancelledAt() { return cancelledAt; }

    /** @param cancelledAt the cancelled at to set */
    public void setCancelledAt(Instant cancelledAt) { this.cancelledAt = cancelledAt; }

    /** @return the cancellation reason */
    public String getCancellationReason() { return cancellationReason; }

    /** @param cancellationReason the cancellation reason to set */
    public void setCancellationReason(String cancellationReason) { this.cancellationReason = cancellationReason; }

    /** @return the created at */
    public Instant getCreatedAt() { return createdAt; }

    /** @return the updated at */
    public Instant getUpdatedAt() { return updatedAt; }
}
