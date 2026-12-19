package com.techtide.stay.payment;

/** State of one payment attempt. */
public enum PaymentState {
    PENDING, SUCCEEDED, FAILED, REFUNDED
}
