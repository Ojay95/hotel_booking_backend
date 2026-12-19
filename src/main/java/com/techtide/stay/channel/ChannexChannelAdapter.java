package com.techtide.stay.channel;

import static com.techtide.stay.inventory.InventoryService.Counter.BOOKED;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.techtide.stay.booking.*;
import com.techtide.stay.common.ApiException;
import com.techtide.stay.common.Tokens;
import com.techtide.stay.hotel.RoomType;
import com.techtide.stay.hotel.RoomTypeRepository;
import com.techtide.stay.inventory.DayInventory;
import com.techtide.stay.inventory.InventoryChangedEvent;
import com.techtide.stay.inventory.InventoryService;
import com.techtide.stay.notification.NotificationService;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;

/** Channex implementation of {@link ChannelPushPort}: ARI availability push and reservation webhooks. */
@Component
public class ChannexChannelAdapter implements ChannelPushPort {
    private static final Logger log = LoggerFactory.getLogger(ChannexChannelAdapter.class);

    /**
     * One room line of an incoming reservation, resolved to our room type.
     *
     * @param externalId our idempotency key for this room line
     * @param source     originating OTA
     * @param type       mapped room type
     * @param from       check-in
     * @param to         check-out
     * @param node       the raw room JSON
     */
    private record Line(String externalId, BookingSource source, RoomType type, LocalDate from, LocalDate to, JsonNode node) {}

    private final OtaConnectionRepository connections;
    private final RoomTypeRepository roomTypes;
    private final BookingRepository bookings;
    private final BookingNightRepository nights;
    private final BookingService bookingService;
    private final InventoryService inventory;
    private final NotificationService notifications;
    private final ObjectMapper json;
    private final TransactionTemplate tx;
    private final Clock clock;
    private final RestClient http;
    private final String apiKey;
    private final String webhookSecret;

    /**
     * @param connections    connection data access
     * @param roomTypes      room type data access
     * @param bookings       booking data access
     * @param nights         nightly breakdown data access
     * @param bookingService booking state machine
     * @param inventory      inventory locking service
     * @param notifications  hotel alerts
     * @param json           JSON parser
     * @param tx             programmatic transactions
     * @param clock          time source
     * @param baseUrl        Channex API base URL
     * @param apiKey         Channex API key; blank disables outbound push
     * @param webhookSecret  shared secret used to verify inbound webhooks
     */
    public ChannexChannelAdapter(OtaConnectionRepository connections, RoomTypeRepository roomTypes,
            BookingRepository bookings, BookingNightRepository nights, BookingService bookingService,
            InventoryService inventory, NotificationService notifications, ObjectMapper json,
            TransactionTemplate tx, Clock clock,
            @Value("${app.channex.base-url}") String baseUrl,
            @Value("${app.channex.api-key}") String apiKey,
            @Value("${app.channex.webhook-secret}") String webhookSecret) {
        this.connections = connections;
        this.roomTypes = roomTypes;
        this.bookings = bookings;
        this.nights = nights;
        this.bookingService = bookingService;
        this.inventory = inventory;
        this.notifications = notifications;
        this.json = json;
        this.tx = tx;
        this.clock = clock;
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(Duration.ofSeconds(5));
        f.setReadTimeout(Duration.ofSeconds(10));
        this.http = RestClient.builder().requestFactory(f).baseUrl(baseUrl).build();
        this.apiKey = apiKey;
        this.webhookSecret = webhookSecret;
    }

    /**
     * Pushes availability to Channex in the background once an inventory change has committed.
     *
     * @param event the committed change
     */
    @Async
    @TransactionalEventListener(fallbackExecution = true)
    public void onInventoryChanged(InventoryChangedEvent event) {
        try {
            pushAvailability(event.hotelId(), event.roomTypeId(), event.start(), event.end());
        } catch (RuntimeException e) {
            log.error("Channex push failed for room type {}", event.roomTypeId(), e);
            notifications.alertHotel(event.hotelId(), "CHANNEL_PUSH_FAILED",
                    "Availability for " + event.start() + " to " + event.end() + " could not be sent to Channex.");
        }
    }

    /**
     * Reads current availability from the database and posts it to Channex for each mapped room.
     *
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @param startDate  first night, inclusive
     * @param endDate    end of range, exclusive
     */
    @Override
    public void pushAvailability(UUID hotelId, UUID roomTypeId, LocalDate startDate, LocalDate endDate) {
        if (apiKey.isBlank()) {
            return;
        }
        List<OtaConnection> mapped = connections.findByRoomTypeIdAndSyncModeAndIsEnabledTrue(roomTypeId, SyncMode.CHANNEL_API);
        if (mapped.isEmpty()) {
            return;
        }
        RoomType type = roomTypes.findByIdAndHotelId(roomTypeId, hotelId).orElseThrow(() -> ApiException.notFound("Room type"));
        LocalDate today = LocalDate.now(clock);
        LocalDate from = startDate.isBefore(today) ? today : startDate;
        Map<LocalDate, DayInventory> rows = inventory.read(roomTypeId, from, endDate);
        for (OtaConnection c : mapped) {
            List<Map<String, Object>> values = new ArrayList<>();
            for (LocalDate d = from; d.isBefore(endDate); d = d.plusDays(1)) {
                DayInventory row = rows.get(d);
                values.add(Map.of("property_id", c.getExternalPropertyId(), "room_type_id", c.getExternalRoomId(),
                        "date", d.toString(), "availability", row == null ? type.getTotalUnits() : row.available()));
            }
            if (!values.isEmpty()) {
                http.post().uri("/api/v1/availability").header("user-api-key", apiKey)
                        .contentType(MediaType.APPLICATION_JSON).body(Map.of("values", values))
                        .retrieve().toBodilessEntity();
            }
        }
    }

    /**
     * Verifies the HMAC-SHA256 signature, then creates, modifies or cancels bookings in one transaction.
     * Redelivering the same webhook is harmless: room lines are keyed by external reservation id.
     *
     * @param channel must be {@link Channel#CHANNEX}
     * @param headers request headers with lowercase names; signature is read from {@code x-channex-signature}
     * @param rawBody exact request bytes
     */
    @Override
    public void handleChannelWebhook(Channel channel, Map<String, String> headers, byte[] rawBody) {
        if (channel != Channel.CHANNEX || webhookSecret.isBlank() || !Tokens.safeEquals(
                Tokens.hmacHex("HmacSHA256", webhookSecret, rawBody), headers.get("x-channex-signature"))) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "Invalid signature");
        }
        JsonNode root;
        try {
            root = json.readTree(rawBody);
        } catch (IOException e) {
            throw ApiException.badRequest("Webhook body is not valid JSON");
        }
        String event = root.path("event").asText();
        if (!event.startsWith("booking")) {
            return;
        }
        tx.executeWithoutResult(s -> process(event, root.path("property_id").asText(), root.path("payload")));
    }

    /**
     * Applies one reservation event. All booking rows are locked first, then all inventory ranges
     * in room-type order, which keeps the global lock order intact for multi-room reservations.
     *
     * @param event      Channex event name
     * @param propertyId Channex property id
     * @param payload    reservation body
     */
    private void process(String event, String propertyId, JsonNode payload) {
        String reservationId = payload.path("id").asText();
        if (reservationId.isBlank()) {
            throw ApiException.badRequest("payload.id is required");
        }
        BookingSource source = sourceOf(payload.path("ota_name").asText());
        boolean cancellation = event.contains("cancellation") || "cancelled".equalsIgnoreCase(payload.path("status").asText());

        List<Line> lines = new ArrayList<>();
        int index = 0;
        for (JsonNode room : payload.path("rooms")) {
            List<OtaConnection> match = connections.findByExternalPropertyIdAndExternalRoomIdAndSyncModeAndIsEnabledTrue(
                    propertyId, room.path("room_type_id").asText(), SyncMode.CHANNEL_API);
            if (match.isEmpty()) {
                throw ApiException.badRequest("No enabled mapping for Channex room " + room.path("room_type_id").asText());
            }
            RoomType type = roomTypes.findById(match.get(0).getRoomTypeId()).orElseThrow();
            LocalDate from = LocalDate.parse(room.path("checkin_date").asText());
            LocalDate to = LocalDate.parse(room.path("checkout_date").asText());
            if (!to.isAfter(from)) {
                throw ApiException.badRequest("checkout_date must be after checkin_date");
            }
            lines.add(new Line(reservationId + "#" + index++, source, type, from, to, room));
        }
        if (lines.isEmpty()) {
            throw ApiException.badRequest("payload.rooms is required");
        }
        UUID hotelId = lines.get(0).type().getHotelId();

        // Lock existing booking rows (including lines that a modification has removed).
        Map<String, Booking> existing = new LinkedHashMap<>();
        for (int i = 0; ; i++) {
            String key = reservationId + "#" + i;
            Optional<Booking> found = bookings.findByHotelIdAndSourceAndExternalReservationId(hotelId, source, key);
            if (found.isEmpty() && i >= lines.size()) break;
            found.ifPresent(b -> existing.put(key, bookings.findByIdForUpdate(b.getId()).orElseThrow()));
        }

        // Lock the union of old and new nights for each room type, in a stable order.
        SortedMap<UUID, LocalDate[]> ranges = new TreeMap<>();
        lines.forEach(l -> widen(ranges, l.type().getId(), l.from(), l.to()));
        existing.values().forEach(b -> widen(ranges, b.getRoomTypeId(), b.getCheckInDate(), b.getCheckOutDate()));
        ranges.forEach((id, r) -> inventory.lock(roomTypes.findById(id).orElseThrow(), r[0], r[1]));

        for (Booking b : existing.values()) {
            if (b.getStatus() == BookingStatus.CHECKED_IN || b.getStatus() == BookingStatus.CHECKED_OUT) {
                notifications.alertHotel(hotelId, "OTA_CONFLICT", b.getBookingReference()
                        + " was changed on the OTA after the guest checked in. No automatic change was made.");
                return;
            }
        }
        // Release everything the reservation held before, then re-apply its new shape.
        for (Booking b : existing.values()) {
            if (b.getStatus() == BookingStatus.CONFIRMED) {
                bookingService.cancel(b, "Cancelled or replaced by channel update");
            }
        }
        if (cancellation) {
            return;
        }
        for (Line line : lines) {
            upsert(line, existing.get(line.externalId()), payload);
        }
    }

    /**
     * Creates or rewrites the booking for one room line. If no room is free, the booking is still
     * stored (the OTA has already sold it) but flagged for the hotel to resolve.
     *
     * @param line    the resolved room line
     * @param current existing locked booking for this line, or null
     * @param payload full reservation body, for guest details
     */
    private void upsert(Line line, Booking current, JsonNode payload) {
        Booking b = current == null ? new Booking() : current;
        if (current == null) {
            b.setBookingReference(bookingService.nextReference());
        } else {
            nights.deleteByBookingId(b.getId());
        }
        JsonNode guest = payload.path("customer");
        String currency = payload.path("currency").asText("GBP").toUpperCase(Locale.ROOT);
        long total = toMinor(line.node().path("amount").asText("0"), currency);
        int count = (int) ChronoUnit.DAYS.between(line.from(), line.to());

        b.setHotelId(line.type().getHotelId());
        b.setRoomTypeId(line.type().getId());
        b.setRoomUnitId(null);
        b.setSource(line.source());
        b.setExternalReservationId(line.externalId());
        b.setCheckInDate(line.from());
        b.setCheckOutDate(line.to());
        b.setNights(count);
        b.setRoomsCount(1);
        b.setAdults(line.node().path("occupancy").path("adults").asInt(1));
        b.setChildren(line.node().path("occupancy").path("children").asInt(0));
        String name = (guest.path("name").asText("") + " " + guest.path("surname").asText("")).trim();
        b.setGuestName(name.isEmpty() ? "OTA guest" : name);
        b.setGuestEmail(guest.path("mail").asText(""));
        b.setGuestPhone(guest.path("phone").asText(""));
        b.setCurrency(currency);
        b.setSubtotalMinor(total);
        b.setTaxMinor(0);
        b.setTotalMinor(total);
        b.setDepositDueMinor(0);
        b.setPaymentStatus(PaymentStatus.COLLECT_AT_PROPERTY);
        b.setCancelledAt(null);
        b.setCancellationReason(null);
        b.setConfirmedAt(clock.instant());

        Map<LocalDate, DayInventory> locked = inventory.lock(line.type(), line.from(), line.to());
        if (inventory.hasCapacity(locked, line.from(), line.to(), 1)) {
            inventory.add(line.type(), line.from(), line.to(), 1, BOOKED);
            b.setStatus(BookingStatus.CONFIRMED);
        } else {
            b.setStatus(BookingStatus.NEEDS_REFUND_OR_REASSIGN);
            notifications.alertHotel(b.getHotelId(), "OTA_CONFLICT", "An OTA sold " + line.type().getName() + " from "
                    + line.from() + " to " + line.to() + " but no rooms are free. Booking " + b.getBookingReference() + " needs attention.");
        }
        Booking saved = bookings.save(b);
        for (int i = 0; i < count; i++) {
            BookingNight n = new BookingNight();
            n.setBookingId(saved.getId());
            n.setHotelId(saved.getHotelId());
            n.setRoomTypeId(saved.getRoomTypeId());
            n.setStayDate(line.from().plusDays(i));
            // Split the room total evenly; the first nights absorb any indivisible remainder.
            n.setNightlyRateMinor(total / count + (i < total % count ? 1 : 0));
            nights.save(n);
        }
    }

    /**
     * Grows the stored [min, max) range of a room type to include [from, to).
     *
     * @param ranges ranges keyed by room type id, updated in place
     * @param id     room type id
     * @param from   first night, inclusive
     * @param to     end of range, exclusive
     */
    private void widen(Map<UUID, LocalDate[]> ranges, UUID id, LocalDate from, LocalDate to) {
        ranges.merge(id, new LocalDate[]{from, to}, (a, n) -> new LocalDate[]{
                a[0].isBefore(n[0]) ? a[0] : n[0], a[1].isAfter(n[1]) ? a[1] : n[1]});
    }

    /**
     * @param otaName Channex's name for the OTA
     * @return the matching booking source
     */
    private BookingSource sourceOf(String otaName) {
        String n = otaName.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        if (n.contains("booking")) return BookingSource.BOOKING_COM;
        if (n.contains("airbnb")) return BookingSource.AIRBNB;
        if (n.contains("expedia")) return BookingSource.EXPEDIA;
        throw ApiException.badRequest("Unsupported OTA: " + otaName);
    }

    /**
     * @param amount   decimal amount as text, e.g. "123.45"
     * @param currency ISO 4217 code
     * @return the amount in that currency's minor units
     */
    private long toMinor(String amount, String currency) {
        int digits = Currency.getInstance(currency).getDefaultFractionDigits();
        return new BigDecimal(amount).movePointRight(digits).setScale(0, RoundingMode.HALF_UP).longValueExact();
    }
}
