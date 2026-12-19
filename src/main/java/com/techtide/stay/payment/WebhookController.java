package com.techtide.stay.payment;

import com.techtide.stay.channel.Channel;
import com.techtide.stay.channel.ChannelPushPort;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

/** Inbound webhooks. No JWT: each request is authenticated by a signature over its raw body. */
@RestController
@RequestMapping("/api/webhooks")
@Tag(name = "Webhooks")
public class WebhookController {
    private final PaymentService payments;
    private final ChannelPushPort channels;

    /**
     * @param payments payment webhook processing
     * @param channels channel manager webhook processing
     */
    public WebhookController(PaymentService payments, ChannelPushPort channels) {
        this.payments = payments;
        this.channels = channels;
    }

    /**
     * @param hotelId   hotel whose Stripe account sent the event
     * @param signature Stripe-Signature header
     * @param body      raw request bytes
     */
    @PostMapping("/stripe/{hotelId}")
    @Operation(summary = "Stripe webhook for one hotel")
    public void stripe(@PathVariable UUID hotelId,
            @RequestHeader(value = "Stripe-Signature", required = false) String signature, @RequestBody byte[] body) {
        payments.handleStripeWebhook(hotelId, signature, body);
    }

    /**
     * @param hotelId   hotel whose Paystack account sent the event
     * @param signature x-paystack-signature header
     * @param body      raw request bytes
     */
    @PostMapping("/paystack/{hotelId}")
    @Operation(summary = "Paystack webhook for one hotel")
    public void paystack(@PathVariable UUID hotelId,
            @RequestHeader(value = "x-paystack-signature", required = false) String signature, @RequestBody byte[] body) {
        payments.handlePaystackWebhook(hotelId, signature, body);
    }

    /**
     * @param headers all request headers
     * @param body    raw request bytes
     */
    @PostMapping("/channex")
    @Operation(summary = "Channex reservation webhook")
    public void channex(@RequestHeader HttpHeaders headers, @RequestBody byte[] body) {
        Map<String, String> flat = new HashMap<>();
        headers.forEach((name, values) -> {
            if (!values.isEmpty()) flat.put(name.toLowerCase(Locale.ROOT), values.get(0));
        });
        channels.handleChannelWebhook(Channel.CHANNEX, flat, body);
    }
}
