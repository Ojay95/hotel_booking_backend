package com.techtide.stay.payment;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techtide.stay.booking.*;
import com.techtide.stay.common.ApiException;
import com.techtide.stay.common.Tokens;
import com.techtide.stay.hotel.Hotel;
import com.techtide.stay.hotel.HotelRepository;
import com.techtide.stay.notification.NotificationService;
import io.swagger.v3.oas.annotations.media.Schema;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.*;

import jakarta.validation.constraints.Size;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;


/** Creates Stripe and Paystack payments with each hotel's own keys, and processes their signed webhooks. */
@Service
public class PaymentService {
    private static final long STRIPE_TOLERANCE_SECONDS = 300;

    /** Stripe checkout details for the browser. */
    @Schema(name = "StripeIntentResponse")
    public record StripeIntent(String clientSecret, String publishableKey) {}


    /** Paystack checkout details for the browser. */
    @Schema(name = "PaystackInitResponse")
    public record PaystackInit(String authorizationUrl, String reference) {}

    private final BookingService bookingService;
    private final PaymentRepository payments;
    private final HotelRepository hotels;
    private final CredentialCryptoService crypto;
    private final NotificationService notifications;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final RestClient stripe;
    private final RestClient paystack;
    private final boolean autoRefund;
    @Value("${app.hosted-origins}")
    private String hostedOrigins;

    /**
     * @param bookingService booking state machine
     * @param payments       payment data access
     * @param hotels         hotel data access
     * @param crypto         secret decryption
     * @param notifications  hotel alerts
     * @param json           JSON parser
     * @param tx             programmatic transactions, so no DB transaction spans a provider HTTP call
     * @param clock          time source
     * @param stripeUrl      Stripe API base URL
     * @param paystackUrl    Paystack API base URL
     * @param autoRefund     whether to refund automatically when a paid booking cannot be honoured
     */
    public PaymentService(BookingService bookingService, PaymentRepository payments, HotelRepository hotels,
            CredentialCryptoService crypto, NotificationService notifications, ObjectMapper json,
            TransactionTemplate tx, Clock clock,
            @Value("${app.payments.stripe-base-url}") String stripeUrl,
            @Value("${app.payments.paystack-base-url}") String paystackUrl,
            @Value("${app.payments.auto-refund-on-sold-out}") boolean autoRefund) {
        this.bookingService = bookingService;
        this.payments = payments;
        this.hotels = hotels;
        this.crypto = crypto;
        this.notifications = notifications;
        this.json = json;
        this.tx = tx;
        this.clock = clock;
        this.stripe = client(stripeUrl);
        this.paystack = client(paystackUrl);
        this.autoRefund = autoRefund;
    }

    /**
     * @param baseUrl provider base URL
     * @return an HTTP client with sane timeouts
     */
    private static RestClient client(String baseUrl) {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(5));
        f.setReadTimeout(Duration.ofSeconds(15));
        return RestClient.builder().requestFactory(f).baseUrl(baseUrl).build();
    }

    /**
     * Creates a Stripe PaymentIntent for the deposit due on a held booking.
     *
     * @param hotel     hotel resolved from the widget key
     * @param reference booking reference
     * @param token     guest token
     * @return client secret and the hotel's publishable key
     */
    public StripeIntent createStripeIntent(Hotel hotel, String reference, String token) {
        Booking b = payable(hotel, reference, token, "STRIPE");
        String secret = secret(hotel.getStripeSecretEncrypted(), "Stripe");
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("amount", Long.toString(b.getDepositDueMinor()));
        form.add("currency", b.getCurrency().toLowerCase(Locale.ROOT));
        form.add("automatic_payment_methods[enabled]", "true");
        form.add("metadata[hotelId]", hotel.getId().toString());
        form.add("metadata[bookingId]", b.getId().toString());
        form.add("metadata[bookingReference]", b.getBookingReference());
        JsonNode res;
        try {
            res = stripe.post().uri("/v1/payment_intents")
                    .header("Authorization", "Bearer " + secret)
                    .header("Idempotency-Key", "pi-" + b.getId())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form).retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Stripe did not accept the payment request");
        }
        recordPending(b, PaymentProvider.STRIPE, res.path("id").asText());
        return new StripeIntent(res.path("client_secret").asText(), hotel.getStripePublishableKey());
    }

    /**
     * Initialises a Paystack transaction for the deposit due on a held booking.
     *
     * @param hotel       hotel resolved from the widget key
     * @param reference   booking reference
     * @param token       guest token
     * @param callbackUrl optional page to send the guest back to after paying; must be an allowed origin
     * @return the Paystack checkout URL and transaction reference
     */
    public PaystackInit initializePaystack(Hotel hotel, String reference, String token, String callbackUrl) {
        String callback = checkedCallback(hotel, callbackUrl);
        Booking b = payable(hotel, reference, token, "PAYSTACK");
        String secret = secret(hotel.getPaystackSecretEncrypted(), "Paystack");
        String txRef = b.getBookingReference() + "-" + UUID.randomUUID().toString().substring(0, 8);
        // Recorded before the remote call, so a very fast webhook always finds its row.
        recordPending(b, PaymentProvider.PAYSTACK, txRef);
        Map<String, Object> payload = new HashMap<>();
        payload.put("email", b.getGuestEmail());
        payload.put("amount", b.getDepositDueMinor());
        payload.put("currency", b.getCurrency());
        payload.put("reference", txRef);
        payload.put("metadata", Map.of("hotelId", hotel.getId().toString(), "bookingId", b.getId().toString(),
                "bookingReference", b.getBookingReference()));
        if (callback != null) {
            payload.put("callback_url", callback);
        }
        JsonNode res;
        try {
            res = paystack.post().uri("/transaction/initialize")
                    .header("Authorization", "Bearer " + secret)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(payload).retrieve().body(JsonNode.class);
        } catch (RestClientException e) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "Paystack did not accept the payment request");
        }
        return new PaystackInit(res.path("data").path("authorization_url").asText(), txRef);
    }

    /**
     * Accepts a callback URL only if its origin is one of the hotel's allowed origins or the hosted page.
     *
     * @param hotel the hotel
     * @param url   requested callback URL, may be null or blank
     * @return the validated URL, or null if none was given
     */
    private String checkedCallback(Hotel hotel, String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        try {
            URI u = URI.create(url.trim());
            String origin = (u.getScheme() + "://" + u.getHost() + (u.getPort() == -1 ? "" : ":" + u.getPort())).toLowerCase();
            boolean webScheme = "https".equals(u.getScheme()) || "http".equals(u.getScheme());
            if (webScheme && (hotel.getAllowedOrigins().contains(origin)
                    || Arrays.asList(hostedOrigins.split("\\s*,\\s*")).contains(origin))) {
                return u.toString();
            }
        } catch (IllegalArgumentException | NullPointerException e) {
            // falls through to the error below
        }
        throw ApiException.badRequest("callbackUrl must be on one of this hotel's allowed origins");
    }

    /**
     * Verifies and processes a Stripe webhook delivery.
     *
     * @param hotelId   hotel id from the webhook URL
     * @param signature value of the {@code Stripe-Signature} header
     * @param rawBody   exact request bytes
     */
    public void handleStripeWebhook(UUID hotelId, String signature, byte[] rawBody) {
        Hotel hotel = hotels.findById(hotelId).orElseThrow(() -> ApiException.notFound("Hotel"));
        if (hotel.getStripeWebhookSecretEncrypted() == null
                || !validStripeSignature(crypto.decrypt(hotel.getStripeWebhookSecretEncrypted()), signature, rawBody)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }
        JsonNode event = parse(rawBody);
        if (!"payment_intent.succeeded".equals(event.path("type").asText())) {
            return;
        }
        JsonNode intent = event.path("data").path("object");
        settle(hotel, PaymentProvider.STRIPE, intent.path("id").asText(),
                intent.path("amount_received").asLong(), intent.path("currency").asText(), rawBody);
    }

    /**
     * Verifies and processes a Paystack webhook delivery.
     *
     * @param hotelId   hotel id from the webhook URL
     * @param signature value of the {@code x-paystack-signature} header
     * @param rawBody   exact request bytes
     */
    public void handlePaystackWebhook(UUID hotelId, String signature, byte[] rawBody) {
        Hotel hotel = hotels.findById(hotelId).orElseThrow(() -> ApiException.notFound("Hotel"));
        if (hotel.getPaystackSecretEncrypted() == null || !Tokens.safeEquals(
                Tokens.hmacHex("HmacSHA512", crypto.decrypt(hotel.getPaystackSecretEncrypted()), rawBody), signature)) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }
        JsonNode event = parse(rawBody);
        if (!"charge.success".equals(event.path("event").asText())) {
            return;
        }
        JsonNode data = event.path("data");
        settle(hotel, PaymentProvider.PAYSTACK, data.path("reference").asText(),
                data.path("amount").asLong(), data.path("currency").asText(), rawBody);
    }

    /**
     * Checks a Stripe-Signature header: HMAC-SHA256 over {@code "<timestamp>.<body>"}, within a 5-minute window.
     *
     * @param secret  the endpoint's signing secret
     * @param header  header value, may be null
     * @param rawBody exact request bytes
     * @return true if any v1 signature matches and the timestamp is fresh
     */
    boolean validStripeSignature(String secret, String header, byte[] rawBody) {
        if (header == null) {
            return false;
        }
        String timestamp = null;
        for (String part : header.split(",")) {
            if (part.startsWith("t=")) timestamp = part.substring(2);
        }
        if (timestamp == null || !timestamp.matches("\\d{1,12}")
                || Math.abs(clock.instant().getEpochSecond() - Long.parseLong(timestamp)) > STRIPE_TOLERANCE_SECONDS) {
            return false;
        }
        byte[] signed = (timestamp + "." + new String(rawBody, StandardCharsets.UTF_8)).getBytes(StandardCharsets.UTF_8);
        String expected = Tokens.hmacHex("HmacSHA256", secret, signed);
        for (String part : header.split(",")) {
            if (part.startsWith("v1=") && Tokens.safeEquals(expected, part.substring(3))) return true;
        }
        return false;
    }

    /**
     * Marks a pending payment as succeeded and applies it to its booking, exactly once.
     * The payment row is locked first, so duplicate deliveries wait and then see SUCCEEDED.
     *
     * @param hotel     hotel the webhook was verified for
     * @param provider  payment provider
     * @param reference provider transaction reference
     * @param amount    amount the provider says was received
     * @param currency  currency the provider says was received
     * @param rawBody   verified webhook body, stored for audit
     */
    private void settle(Hotel hotel, PaymentProvider provider, String reference, long amount, String currency, byte[] rawBody) {
        Payment refundable = tx.execute(status -> {
            Payment p = payments.findForUpdate(provider, reference).orElse(null);
            if (p == null || !p.getHotelId().equals(hotel.getId())) {
                // Not a payment this platform created; the hotel may use the same account for other sales.
                return null;
            }
            if (p.getStatus() == PaymentState.SUCCEEDED || p.getStatus() == PaymentState.REFUNDED) {
                return null;
            }
            if (amount != p.getAmountMinor() || !p.getCurrency().equalsIgnoreCase(currency)) {
                p.setStatus(PaymentState.FAILED);
                notifications.alertHotel(hotel.getId(), "PAYMENT_MISMATCH", "Payment " + reference + " arrived as "
                        + amount + " " + currency + " but " + p.getAmountMinor() + " " + p.getCurrency() + " was expected.");
                return null;
            }
            p.setStatus(PaymentState.SUCCEEDED);
            p.setRawPayload(toMap(rawBody));
            return bookingService.applyPayment(p.getBookingId(), amount) ? p : null;
        });
        if (refundable != null && autoRefund) {
            refund(hotel, refundable);
        }
    }

    /**
     * Refunds a payment with the hotel's own keys. Runs after the settling transaction has committed.
     * A provider failure is reported to the hotel for manual handling.
     *
     * @param hotel   the hotel
     * @param payment the succeeded payment to refund
     */
    private void refund(Hotel hotel, Payment payment) {
        try {
            if (payment.getProvider() == PaymentProvider.STRIPE) {
                MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
                form.add("payment_intent", payment.getProviderReference());
                stripe.post().uri("/v1/refunds")
                        .header("Authorization", "Bearer " + crypto.decrypt(hotel.getStripeSecretEncrypted()))
                        .header("Idempotency-Key", "refund-" + payment.getId())
                        .contentType(MediaType.APPLICATION_FORM_URLENCODED).body(form).retrieve().toBodilessEntity();
                tx.executeWithoutResult(s -> payments.findForUpdate(payment.getProvider(), payment.getProviderReference())
                        .ifPresent(p -> p.setStatus(PaymentState.REFUNDED)));
            } else {
                // Paystack refunds are asynchronous; acceptance here means "queued".
                paystack.post().uri("/refund")
                        .header("Authorization", "Bearer " + crypto.decrypt(hotel.getPaystackSecretEncrypted()))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("transaction", payment.getProviderReference())).retrieve().toBodilessEntity();
            }
            notifications.alertHotel(hotel.getId(), "AUTO_REFUND_SUBMITTED", "A refund was submitted for " + payment.getProviderReference());
        } catch (RestClientException e) {
            notifications.alertHotel(hotel.getId(), "AUTO_REFUND_FAILED",
                    "Automatic refund of " + payment.getProviderReference() + " failed. Please refund it manually.");
        }
    }

    /**
     * Loads a booking and checks it can be paid online with the requested provider right now.
     *
     * @param hotel     hotel resolved from the widget key
     * @param reference booking reference
     * @param token     guest token
     * @param option    STRIPE or PAYSTACK
     * @return the payable booking
     */
    private Booking payable(Hotel hotel, String reference, String token, String option) {
        Booking b = bookingService.findForGuest(hotel, reference, token);
        if (!bookingService.paymentOptions(hotel, b.getDepositDueMinor()).contains(option)) {
            throw ApiException.badRequest("This hotel does not accept " + option + " for this booking");
        }
        if (b.getStatus() != BookingStatus.PENDING_PAYMENT || !b.getHoldExpiresAt().isAfter(clock.instant())) {
            throw ApiException.conflict("This hold has expired or is no longer open");
        }
        return b;
    }

    /**
     * Inserts a PENDING payment row unless the same provider reference is already recorded.
     *
     * @param b         booking being paid
     * @param provider  payment provider
     * @param reference provider transaction reference
     */
    private void recordPending(Booking b, PaymentProvider provider, String reference) {
        if (payments.findByProviderAndProviderReference(provider, reference).isPresent()) {
            return;
        }
        Payment p = new Payment();
        p.setHotelId(b.getHotelId());
        p.setBookingId(b.getId());
        p.setProvider(provider);
        p.setProviderReference(reference);
        p.setAmountMinor(b.getDepositDueMinor());
        p.setCurrency(b.getCurrency());
        p.setStatus(PaymentState.PENDING);
        payments.save(p);
    }

    /**
     * @param encrypted stored ciphertext, may be null
     * @param provider  provider name for the error message
     * @return the decrypted secret key
     */
    private String secret(String encrypted, String provider) {
        if (encrypted == null) {
            throw ApiException.badRequest("This hotel has not connected " + provider);
        }
        return crypto.decrypt(encrypted);
    }

    /**
     * @param rawBody verified webhook bytes
     * @return the parsed JSON tree
     */
    private JsonNode parse(byte[] rawBody) {
        try {
            return json.readTree(rawBody);
        } catch (IOException e) {
            throw ApiException.badRequest("Webhook body is not valid JSON");
        }
    }

    /**
     * @param rawBody verified webhook bytes
     * @return the body as a map, for storage in a JSONB column
     */
    private Map<String, Object> toMap(byte[] rawBody) {
        try {
            return json.readValue(rawBody, new TypeReference<Map<String, Object>>() {});
        } catch (IOException e) {
            throw ApiException.badRequest("Webhook body is not valid JSON");
        }
    }
}
