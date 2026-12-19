package com.techtide.stay.booking;

import com.techtide.stay.inventory.RateService;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Request and response bodies for booking endpoints. */
public final class BookingDtos {
    /** Holder class, not instantiable. */
    private BookingDtos() {}

    /** Guest request to hold rooms at checkout. */
    public record HoldRequest(
            @NotNull UUID roomTypeId,
            @NotNull LocalDate checkIn,
            @NotNull LocalDate checkOut,
            @Min(1) @Max(20) int roomsCount,
            @Min(1) int adults,
            @Min(0) int children,
            @NotBlank @Size(max = 255) String guestName,
            @NotBlank @Email @Size(max = 255) String guestEmail,
            @NotBlank @Size(max = 64) String guestPhone,
            @Size(max = 64) String guestCountry,
            @Size(max = 2000) String specialRequests,
            @Schema(description = "DIRECT_WIDGET (default) or DIRECT_LINK") BookingSource source) {}

    /** Result of a successful hold. */
    public record HoldResponse(
            String bookingReference,
            @Schema(description = "Secret for this booking. Send it as X-Booking-Token on later guest calls. Shown once.") String guestToken,
            Instant holdExpiresAt, String currency, RateService.Quote quote, List<String> paymentOptions) {}

    /** What a guest sees when looking up their booking. */
    public record GuestBookingView(
            String bookingReference, BookingStatus status, PaymentStatus paymentStatus,
            LocalDate checkIn, LocalDate checkOut, int nights, int roomsCount, String guestName, String currency,
            long totalMinor, long depositDueMinor, long amountPaidMinor, Instant holdExpiresAt) {
        /**
         * @param b booking entity
         * @return the guest-safe view of the booking
         */
        public static GuestBookingView of(Booking b) {
            return new GuestBookingView(b.getBookingReference(), b.getStatus(), b.getPaymentStatus(),
                    b.getCheckInDate(), b.getCheckOutDate(), b.getNights(), b.getRoomsCount(), b.getGuestName(),
                    b.getCurrency(), b.getTotalMinor(), b.getDepositDueMinor(), b.getAmountPaidMinor(), b.getHoldExpiresAt());
        }
    }

    /** What hotel staff see for a booking. */
    public record AdminBookingView(
            UUID id, String bookingReference, BookingSource source, String externalReservationId,
            BookingStatus status, PaymentStatus paymentStatus, UUID roomTypeId, UUID roomUnitId,
            LocalDate checkIn, LocalDate checkOut, int nights, int roomsCount, int adults, int children,
            String guestName, String guestEmail, String guestPhone, String guestCountry, String specialRequests,
            String currency, long subtotalMinor, long taxMinor, long totalMinor, long depositDueMinor, long amountPaidMinor,
            Instant holdExpiresAt, Instant confirmedAt, Instant cancelledAt, String cancellationReason, Instant createdAt) {
        /**
         * @param b booking entity
         * @return the staff view of the booking
         */
        public static AdminBookingView of(Booking b) {
            return new AdminBookingView(b.getId(), b.getBookingReference(), b.getSource(), b.getExternalReservationId(),
                    b.getStatus(), b.getPaymentStatus(), b.getRoomTypeId(), b.getRoomUnitId(), b.getCheckInDate(),
                    b.getCheckOutDate(), b.getNights(), b.getRoomsCount(), b.getAdults(), b.getChildren(), b.getGuestName(),
                    b.getGuestEmail(), b.getGuestPhone(), b.getGuestCountry(), b.getSpecialRequests(), b.getCurrency(),
                    b.getSubtotalMinor(), b.getTaxMinor(), b.getTotalMinor(), b.getDepositDueMinor(), b.getAmountPaidMinor(),
                    b.getHoldExpiresAt(), b.getConfirmedAt(), b.getCancelledAt(), b.getCancellationReason(), b.getCreatedAt());
        }
    }

    /** Staff request to record a walk-in or phone booking. */
    public record WalkInRequest(
            @NotNull UUID roomTypeId,
            @NotNull LocalDate checkIn,
            @NotNull LocalDate checkOut,
            @Min(1) @Max(100) int roomsCount,
            @Min(1) int adults,
            @Min(0) int children,
            @NotBlank String guestName,
            @NotBlank @Email String guestEmail,
            @NotBlank String guestPhone,
            String specialRequests,
            @Schema(description = "WALK_IN (default) or PHONE") BookingSource source) {}

    /** Actions staff can take on a booking. */
    public enum StatusAction { ASSIGN_UNIT, CHECK_IN, CHECK_OUT, CANCEL, NO_SHOW, MARK_PAID }

    /** Staff request to change a booking's state. */
    public record StatusUpdateRequest(
            @NotNull StatusAction action,
            @Schema(description = "Required for ASSIGN_UNIT, optional for CHECK_IN") UUID roomUnitId,
            @Schema(description = "Optional, used by CANCEL") String reason) {}
}
