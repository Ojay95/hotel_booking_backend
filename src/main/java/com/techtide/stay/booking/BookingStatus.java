package com.techtide.stay.booking;

/** Lifecycle state of a booking. */
public enum BookingStatus {
    PENDING_PAYMENT, CONFIRMED, CHECKED_IN, CHECKED_OUT, CANCELLED, EXPIRED, NO_SHOW, NEEDS_REFUND_OR_REASSIGN
}
