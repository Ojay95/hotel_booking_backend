package com.techtide.stay.hotel;

import static com.techtide.stay.inventory.InventoryService.Counter.BLOCKED;

import com.techtide.stay.common.ApiException;
import com.techtide.stay.common.Tokens;
import com.techtide.stay.hotel.HotelDtos.*;
import com.techtide.stay.inventory.DayInventory;
import com.techtide.stay.inventory.InventoryService;
import com.techtide.stay.inventory.RateService;
import com.techtide.stay.payment.CredentialCryptoService;
import java.net.URI;
import java.sql.Date;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Administration of a hotel's profile, rooms, prices and manual inventory blocks. */
@Service
public class HotelAdminService {
    private final HotelRepository hotels;
    private final RoomTypeRepository roomTypes;
    private final RoomUnitRepository units;
    private final RateRuleRepository rules;
    private final InventoryService inventory;
    private final RateService rates;
    private final CredentialCryptoService crypto;
    private final JdbcTemplate jdbc;
    private final Clock clock;
    private final String baseUrl;

    /**
     * @param hotels    hotel data access
     * @param roomTypes room type data access
     * @param units     room unit data access
     * @param rules     rate rule data access
     * @param inventory inventory locking service
     * @param rates     pricing service
     * @param crypto    secret encryption
     * @param jdbc      JDBC access for manual blocks
     * @param clock     time source
     * @param baseUrl   public URL of this API, used to build iCal and webhook links
     */
    public HotelAdminService(HotelRepository hotels, RoomTypeRepository roomTypes, RoomUnitRepository units,
            RateRuleRepository rules, InventoryService inventory, RateService rates, CredentialCryptoService crypto,
            JdbcTemplate jdbc, Clock clock, @Value("${app.public-base-url}") String baseUrl) {
        this.hotels = hotels;
        this.roomTypes = roomTypes;
        this.units = units;
        this.rules = rules;
        this.inventory = inventory;
        this.rates = rates;
        this.crypto = crypto;
        this.jdbc = jdbc;
        this.clock = clock;
        this.baseUrl = baseUrl.replaceAll("/+$", "");
    }

    /**
     * @param hotelId hotel id
     * @return the hotel's profile
     */
    public HotelView get(UUID hotelId) {
        return HotelView.of(hotel(hotelId));
    }

    /**
     * Applies a partial update to the hotel's profile.
     *
     * @param hotelId hotel id
     * @param p       fields to change
     * @return the updated profile
     */
    @Transactional
    public HotelView patch(UUID hotelId, HotelPatch p) {
        Hotel h = hotel(hotelId);
        if (p.name() != null) h.setName(p.name());
        if (p.currency() != null) h.setCurrency(p.currency());
        if (p.timezone() != null) {
            try {
                h.setTimezone(ZoneId.of(p.timezone()).getId());
            } catch (DateTimeException e) {
                throw ApiException.badRequest("Unknown timezone");
            }
        }
        if (p.countryCode() != null) h.setCountryCode(p.countryCode());
        if (p.addressLine() != null) h.setAddressLine(p.addressLine());
        if (p.city() != null) h.setCity(p.city());
        if (p.postcode() != null) h.setPostcode(p.postcode());
        if (p.contactEmail() != null) h.setContactEmail(p.contactEmail());
        if (p.contactPhone() != null) h.setContactPhone(p.contactPhone());
        if (p.allowedOrigins() != null) h.setAllowedOrigins(p.allowedOrigins().stream().map(this::origin).toList());
        if (p.brandConfig() != null) h.setBrandConfig(p.brandConfig());
        if (p.taxPercent() != null) h.setTaxPercent(p.taxPercent());
        if (p.holdTtlMinutes() != null) h.setHoldTtlMinutes(p.holdTtlMinutes());
        if (p.otaCommissionBaselinePercent() != null) h.setOtaCommissionBaselinePercent(p.otaCommissionBaselinePercent());
        if (p.checkInTime() != null) h.setCheckInTime(p.checkInTime());
        if (p.checkOutTime() != null) h.setCheckOutTime(p.checkOutTime());
        if (Boolean.TRUE.equals(p.rotateWidgetKey())) h.setWidgetPublicKey(Tokens.random("pk_live_"));
        return HotelView.of(h);
    }

    /**
     * Saves payment mode and keys. Secret values are encrypted before they touch the database.
     *
     * @param hotelId hotel id
     * @param r       new settings
     * @return masked settings
     */
    @Transactional
    public PaymentSettingsView updatePaymentSettings(UUID hotelId, PaymentSettingsRequest r) {
        Hotel h = hotel(hotelId);
        if (r.depositPercent() != null) h.setDepositPercent(r.depositPercent());
        if (r.stripePublishableKey() != null) h.setStripePublishableKey(blankToNull(r.stripePublishableKey()));
        if (r.paystackPublicKey() != null) h.setPaystackPublicKey(blankToNull(r.paystackPublicKey()));
        if (r.stripeSecretKey() != null) h.setStripeSecretEncrypted(encrypt(r.stripeSecretKey()));
        if (r.stripeWebhookSecret() != null) h.setStripeWebhookSecretEncrypted(encrypt(r.stripeWebhookSecret()));
        if (r.paystackSecretKey() != null) h.setPaystackSecretEncrypted(encrypt(r.paystackSecretKey()));
        PaymentMode m = r.paymentMode();
        boolean stripe = m == PaymentMode.STRIPE || m == PaymentMode.STRIPE_OR_ARRIVAL;
        boolean paystack = m == PaymentMode.PAYSTACK || m == PaymentMode.PAYSTACK_OR_ARRIVAL;
        if (stripe && (h.getStripePublishableKey() == null || h.getStripeSecretEncrypted() == null || h.getStripeWebhookSecretEncrypted() == null)) {
            throw ApiException.badRequest("Stripe needs a publishable key, a secret key and a webhook secret");
        }
        if (paystack && (h.getPaystackPublicKey() == null || h.getPaystackSecretEncrypted() == null)) {
            throw ApiException.badRequest("Paystack needs a public key and a secret key");
        }
        h.setPaymentMode(m);
        return paymentView(h);
    }

    /**
     * @param hotelId hotel id
     * @return the current payment settings, with secrets reduced to true/false flags
     */
    public PaymentSettingsView getPaymentSettings(UUID hotelId) {
        return paymentView(hotel(hotelId));
    }

    /**
     * @param h hotel entity
     * @return masked payment settings plus the webhook URLs to register with Stripe and Paystack
     */
    private PaymentSettingsView paymentView(Hotel h) {
        return new PaymentSettingsView(h.getPaymentMode(), h.getDepositPercent(), h.getStripePublishableKey(),
                h.getStripeSecretEncrypted() != null, h.getStripeWebhookSecretEncrypted() != null,
                h.getPaystackPublicKey(), h.getPaystackSecretEncrypted() != null,
                baseUrl + "/api/webhooks/stripe/" + h.getId(), baseUrl + "/api/webhooks/paystack/" + h.getId());
    }
    /**
     * @param hotelId hotel id
     * @return the hotel's room types in display order
     */
    public List<RoomTypeView> listRoomTypes(UUID hotelId) {
        return roomTypes.findByHotelIdOrderBySortOrderAscNameAsc(hotelId).stream().map(RoomTypeView::of).toList();
    }

    /**
     * @param hotelId hotel id
     * @param id      room type id
     * @return one room type
     */
    public RoomTypeView getRoomType(UUID hotelId, UUID id) {
        return RoomTypeView.of(roomType(hotelId, id));
    }

    /**
     * Creates a room type, or replaces an existing one. A change to the unit count is carried
     * into future inventory in the same transaction.
     *
     * @param hotelId hotel id
     * @param id      room type to replace, or null to create
     * @param r       new values
     * @return the saved room type
     */
    @Transactional
    public RoomTypeView saveRoomType(UUID hotelId, UUID id, RoomTypeRequest r) {
        RoomType t = id == null ? new RoomType() : roomType(hotelId, id);
        boolean resized = id != null && t.getTotalUnits() != r.totalUnits();
        t.setHotelId(hotelId);
        t.setName(r.name());
        t.setSlug(r.slug());
        t.setDescription(r.description());
        t.setMaxAdults(r.maxAdults());
        t.setMaxChildren(r.maxChildren());
        t.setBedConfig(r.bedConfig());
        t.setSizeSqm(r.sizeSqm());
        t.setBaseNightlyRateMinor(r.baseNightlyRateMinor());
        t.setTotalUnits(r.totalUnits());
        t.setAmenities(r.amenities() == null ? List.of() : r.amenities());
        t.setImages(r.images() == null ? List.of() : r.images());
        t.setSortOrder(r.sortOrder());
        t.setActive(r.isActive() == null || r.isActive());
        t = roomTypes.saveAndFlush(t);
        if (resized) {
            inventory.resize(t, today(hotelId));
        }
        return RoomTypeView.of(t);
    }

    /**
     * Deletes a room type. The database refuses (409) if any booking references it.
     *
     * @param hotelId hotel id
     * @param id      room type id
     */
    public void deleteRoomType(UUID hotelId, UUID id) {
        roomTypes.delete(roomType(hotelId, id));
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @return the physical rooms of the type, each with its iCal export URL
     */
    public List<RoomUnitView> listUnits(UUID hotelId, UUID roomTypeId) {
        roomType(hotelId, roomTypeId);
        return units.findByRoomTypeIdOrderByUnitCodeAsc(roomTypeId).stream().map(this::view).toList();
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @param unitId     unit id
     * @return one physical room
     */
    public RoomUnitView getUnit(UUID hotelId, UUID roomTypeId, UUID unitId) {
        return view(unit(hotelId, roomTypeId, unitId));
    }

    /**
     * Creates a physical room, or replaces an existing one.
     *
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @param unitId     unit to replace, or null to create
     * @param r          new values
     * @return the saved unit
     */
    public RoomUnitView saveUnit(UUID hotelId, UUID roomTypeId, UUID unitId, RoomUnitRequest r) {
        roomType(hotelId, roomTypeId);
        RoomUnit u;
        if (unitId == null) {
            u = new RoomUnit();
            u.setHotelId(hotelId);
            u.setRoomTypeId(roomTypeId);
            u.setIcalExportToken(UUID.randomUUID());
        } else {
            u = unit(hotelId, roomTypeId, unitId);
        }
        u.setUnitCode(r.unitCode());
        u.setFloor(r.floor());
        u.setStatus(r.status() == null ? UnitStatus.AVAILABLE : r.status());
        return view(units.save(u));
    }

    /**
     * Deletes a physical room. Refused while blocks or channel connections point at it,
     * because cascading them away would strand their blocked inventory.
     *
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @param unitId     unit id
     */
    public void deleteUnit(UUID hotelId, UUID roomTypeId, UUID unitId) {
        RoomUnit u = unit(hotelId, roomTypeId, unitId);
        Boolean inUse = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM inventory_blocks WHERE room_unit_id = ?)
                    OR EXISTS (SELECT 1 FROM ota_connections WHERE room_unit_id = ?)
                """, Boolean.class, unitId, unitId);
        if (Boolean.TRUE.equals(inUse)) {
            throw ApiException.conflict("Remove this unit's inventory blocks and OTA connections first");
        }
        units.delete(u);
    }

    /**
     * @param hotelId hotel id
     * @return all rate rules of the hotel
     */
    public List<RateRuleView> listRules(UUID hotelId) {
        return rules.findByHotelIdOrderByStartDateAsc(hotelId).stream().map(RateRuleView::of).toList();
    }

    /**
     * @param hotelId hotel id
     * @param id      rule id
     * @return one rate rule
     */
    public RateRuleView getRule(UUID hotelId, UUID id) {
        return RateRuleView.of(rule(hotelId, id));
    }

    /**
     * Creates a rate rule, or replaces an existing one.
     *
     * @param hotelId hotel id
     * @param id      rule to replace, or null to create
     * @param r       new values
     * @return the saved rule
     */
    public RateRuleView saveRule(UUID hotelId, UUID id, RateRuleRequest r) {
        roomType(hotelId, r.roomTypeId());
        if (r.endDate().isBefore(r.startDate())) {
            throw ApiException.badRequest("endDate must be on or after startDate");
        }
        RateRule rule = id == null ? new RateRule() : rule(hotelId, id);
        rule.setHotelId(hotelId);
        rule.setRoomTypeId(r.roomTypeId());
        rule.setName(r.name());
        rule.setStartDate(r.startDate());
        rule.setEndDate(r.endDate());
        List<Short> days = r.daysOfWeek() == null || r.daysOfWeek().isEmpty()
                ? List.of((short) 1, (short) 2, (short) 3, (short) 4, (short) 5, (short) 6, (short) 7) : r.daysOfWeek();
        rule.setDaysOfWeek(days.toArray(new Short[0]));
        rule.setOverrideRateMinor(r.overrideRateMinor());
        rule.setMinNights(r.minNights() == null ? 1 : r.minNights());
        rule.setClosed(Boolean.TRUE.equals(r.isClosed()));
        rule.setPriority(r.priority() == null ? 0 : r.priority());
        return RateRuleView.of(rules.save(rule));
    }

    /**
     * @param hotelId hotel id
     * @param id      id of the rule to delete
     */
    public void deleteRule(UUID hotelId, UUID id) {
        rules.delete(rule(hotelId, id));
    }

    /**
     * Builds the availability and price grid for the admin dashboard.
     *
     * @param hotelId hotel id
     * @param from    first night, inclusive
     * @param to      last night, inclusive
     * @return one row per room type, each with one cell per night
     */
    public List<CalendarRoomType> calendar(UUID hotelId, LocalDate from, LocalDate to) {
        long n = ChronoUnit.DAYS.between(from, to);
        if (n < 0 || n > 400) {
            throw ApiException.badRequest("'to' must be on or after 'from', and the range at most 400 days");
        }
        LocalDate end = to.plusDays(1);
        return roomTypes.findByHotelIdOrderBySortOrderAscNameAsc(hotelId).stream().map(t -> {
            Map<LocalDate, DayInventory> rows = inventory.read(t.getId(), from, end);
            List<RateRule> typeRules = rules.findByRoomTypeIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(t.getId(), to, from);
            List<CalendarDay> days = from.datesUntil(end).map(d -> {
                DayInventory i = rows.getOrDefault(d, new DayInventory(d, t.getTotalUnits(), 0, 0, 0));
                return new CalendarDay(d, i.total(), i.available(), i.booked(), i.held(), i.blocked(), rates.effectiveRate(t, typeRules, d));
            }).toList();
            return new CalendarRoomType(t.getId(), t.getName(), days);
        }).toList();
    }

    /**
     * Takes rooms off sale for maintenance or similar.
     *
     * @param hotelId hotel id
     * @param r       what to block
     * @return the created block, whose id is needed to remove it
     */
    @Transactional
    public BlockView block(UUID hotelId, BlockRequest r) {
        if (!r.endDate().isAfter(r.startDate()) || ChronoUnit.DAYS.between(r.startDate(), r.endDate()) > 730) {
            throw ApiException.badRequest("endDate must be 1 to 730 days after startDate");
        }
        RoomType t = roomType(hotelId, r.roomTypeId());
        if (r.roomUnitId() != null) {
            unit(hotelId, t.getId(), r.roomUnitId());
            if (r.roomsCount() != 1) {
                throw ApiException.badRequest("roomsCount must be 1 when blocking a specific unit");
            }
        }
        inventory.reserve(t, r.startDate(), r.endDate(), r.roomsCount(), BLOCKED);
        if (r.roomUnitId() != null && Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM bookings WHERE room_unit_id = ? AND status IN ('CONFIRMED','CHECKED_IN')
                               AND check_in_date < ? AND check_out_date > ?)
                    OR EXISTS (SELECT 1 FROM inventory_blocks WHERE room_unit_id = ? AND start_date < ? AND end_date > ?)
                """, Boolean.class, r.roomUnitId(), Date.valueOf(r.endDate()), Date.valueOf(r.startDate()),
                r.roomUnitId(), Date.valueOf(r.endDate()), Date.valueOf(r.startDate())))) {
            throw ApiException.conflict("That unit is already booked or blocked for part of this range");
        }
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO inventory_blocks (id, hotel_id, room_type_id, room_unit_id, start_date, end_date, rooms_count, reason, created_at)
                VALUES (?, ?, ?, ?::uuid, ?, ?, ?, ?, now())
                """, id, hotelId, t.getId(), r.roomUnitId() == null ? null : r.roomUnitId().toString(),
                Date.valueOf(r.startDate()), Date.valueOf(r.endDate()), r.roomsCount(), r.reason());
        return new BlockView(id, t.getId(), r.roomUnitId(), r.startDate(), r.endDate(), r.roomsCount(), r.reason());
    }

    /**
     * Removes a manual block and puts its rooms back on sale. The row is deleted first, so two
     * simultaneous requests for the same block cannot release the rooms twice.
     *
     * @param hotelId hotel id
     * @param blockId id returned when the block was created
     */
    @Transactional
    public void unblock(UUID hotelId, UUID blockId) {
        List<BlockView> removed = jdbc.query(
                "DELETE FROM inventory_blocks WHERE id = ? AND hotel_id = ? RETURNING *", (rs, i) -> new BlockView(
                        blockId, rs.getObject("room_type_id", UUID.class), rs.getObject("room_unit_id", UUID.class),
                        rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate(),
                        rs.getInt("rooms_count"), rs.getString("reason")), blockId, hotelId);
        if (removed.isEmpty()) {
            throw ApiException.notFound("Block");
        }
        BlockView b = removed.get(0);
        inventory.release(roomType(hotelId, b.roomTypeId()), b.startDate(), b.endDate(), b.roomsCount(), BLOCKED);
    }

    /**
     * @param u room unit entity
     * @return the API view, including the public iCal feed URL
     */
    private RoomUnitView view(RoomUnit u) {
        return new RoomUnitView(u.getId(), u.getRoomTypeId(), u.getUnitCode(), u.getFloor(), u.getStatus(),
                baseUrl + "/api/public/ical/" + u.getIcalExportToken() + ".ics");
    }

    /**
     * @param id hotel id
     * @return the hotel, or a 404 failure
     */
    private Hotel hotel(UUID id) {
        return hotels.findById(id).orElseThrow(() -> ApiException.notFound("Hotel"));
    }

    /**
     * @param hotelId hotel id
     * @param id      room type id
     * @return the room type if it belongs to the hotel, or a 404 failure
     */
    private RoomType roomType(UUID hotelId, UUID id) {
        return roomTypes.findByIdAndHotelId(id, hotelId).orElseThrow(() -> ApiException.notFound("Room type"));
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @param unitId     unit id
     * @return the unit if it belongs to the hotel and room type, or a 404 failure
     */
    private RoomUnit unit(UUID hotelId, UUID roomTypeId, UUID unitId) {
        return units.findByIdAndHotelId(unitId, hotelId).filter(u -> u.getRoomTypeId().equals(roomTypeId))
                .orElseThrow(() -> ApiException.notFound("Room unit"));
    }

    /**
     * @param hotelId hotel id
     * @param id      rule id
     * @return the rule if it belongs to the hotel, or a 404 failure
     */
    private RateRule rule(UUID hotelId, UUID id) {
        return rules.findByIdAndHotelId(id, hotelId).orElseThrow(() -> ApiException.notFound("Rate rule"));
    }

    /**
     * @param hotelId hotel id
     * @return today's date in the hotel's time zone
     */
    private LocalDate today(UUID hotelId) {
        return LocalDate.now(clock.withZone(ZoneId.of(hotel(hotelId).getTimezone())));
    }

    /**
     * @param secret raw secret from the client; blank means "remove"
     * @return ciphertext to store, or null
     */
    private String encrypt(String secret) {
        return secret.isBlank() ? null : crypto.encrypt(secret.trim());
    }

    /**
     * @param s input text
     * @return the text, or null if it is blank
     */
    private String blankToNull(String s) {
        return s.isBlank() ? null : s.trim();
    }

    /**
     * @param value an origin such as {@code https://www.example-hotel.com}
     * @return the origin normalised to scheme://host[:port], as browsers send it
     */
    private String origin(String value) {
        try {
            URI u = URI.create(value.trim().toLowerCase());
            if (u.getHost() == null || !("https".equals(u.getScheme()) || "http".equals(u.getScheme()))) {
                throw new IllegalArgumentException();
            }
            return u.getScheme() + "://" + u.getHost() + (u.getPort() == -1 ? "" : ":" + u.getPort());
        } catch (IllegalArgumentException e) {
            throw ApiException.badRequest("Invalid origin: " + value);
        }
    }

    /**
     * Lists manual blocks that have not ended yet, so staff can find a blockId to remove.
     *
     * @param hotelId hotel id
     * @return active and upcoming blocks, soonest first
     */
    public List<BlockView> listBlocks(UUID hotelId) {
        return jdbc.query("SELECT * FROM inventory_blocks WHERE hotel_id = ? AND end_date > ? ORDER BY start_date, created_at",
                (rs, i) -> new BlockView(rs.getObject("id", UUID.class), rs.getObject("room_type_id", UUID.class),
                        rs.getObject("room_unit_id", UUID.class), rs.getDate("start_date").toLocalDate(),
                        rs.getDate("end_date").toLocalDate(), rs.getInt("rooms_count"), rs.getString("reason")),
                hotelId, Date.valueOf(today(hotelId)));
    }
}
