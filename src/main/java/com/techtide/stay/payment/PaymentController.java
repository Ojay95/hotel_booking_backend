package com.techtide.stay.payment;

import com.techtide.stay.hotel.Hotel;
import com.techtide.stay.payment.PaymentService.PaystackInit;
import com.techtide.stay.payment.PaymentService.StripeIntent;
import com.techtide.stay.security.WidgetAuthFilter;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.web.bind.annotation.*;


/** Public endpoints that start an online payment for a held booking. */
@RestController
@RequestMapping("/api/public/payments")
@SecurityRequirement(name = "widgetKey")
@Tag(name = "Public: Payments")
public class PaymentController {
    /** Identifies the held booking to pay for. */
    public record PayRequest(@NotBlank String bookingReference, @Size(max = 500) String callbackUrl) {}

    private final PaymentService service;

    /** @param service payment orchestration */
    public PaymentController(PaymentService service) {
        this.service = service;
    }

    /**
     * @param hotel hotel resolved from the X-Widget-Key header
     * @param token guest token returned by the hold call
     * @param req   booking to pay for
     * @return Stripe client secret and publishable key
     */
    @PostMapping("/stripe/intent")
    @Operation(summary = "Create a Stripe PaymentIntent with the hotel's own Stripe account")
    public StripeIntent stripe(@RequestAttribute(WidgetAuthFilter.HOTEL_ATTRIBUTE) Hotel hotel,
                               @RequestHeader("X-Booking-Token") String token, @Valid @RequestBody PayRequest req) {
        return service.createStripeIntent(hotel, req.bookingReference(), token);
    }

    /**
     * @param hotel hotel resolved from the X-Widget-Key header
     * @param token guest token returned by the hold call
     * @param req   booking to pay for
     * @return Paystack checkout URL and reference
     */
    @PostMapping("/paystack/initialize")
    @Operation(summary = "Initialise a Paystack transaction with the hotel's own Paystack account")
    public PaystackInit paystack(@RequestAttribute(WidgetAuthFilter.HOTEL_ATTRIBUTE) Hotel hotel,
                                 @RequestHeader("X-Booking-Token") String token, @Valid @RequestBody PayRequest req) {
        return service.initializePaystack(hotel, req.bookingReference(), token, req.callbackUrl());
    }
}
