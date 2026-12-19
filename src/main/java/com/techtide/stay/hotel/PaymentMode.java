package com.techtide.stay.hotel;

/** How a hotel collects money from direct guests. */
public enum PaymentMode {
    STRIPE, PAYSTACK, STRIPE_OR_ARRIVAL, PAYSTACK_OR_ARRIVAL, PAY_ON_ARRIVAL
}
