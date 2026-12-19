package com.techtide.stay.booking;

import static com.techtide.stay.inventory.InventoryService.Counter.BOOKED;
import static com.techtide.stay.inventory.InventoryService.Counter.HELD;

import com.techtide.stay.booking.BookingDtos.*;
import com.techtide.stay.common.ApiException;
import com.techtide.stay.common.RoomUnavailableException;
import com.techtide.stay.common.Tokens;
import com.techtide.stay.hotel.*;
import com.techtide.stay.inventory.InventoryService;
import com.techtide.stay.inventory.RateService;
import com.techtide.stay.notification.NotificationService;
import jakarta.persistence.EntityManager;
import jakarta.persistence.criteria.Predicate;
import java.sql.Date;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Owns the booking state machine. Lock order is always: booking row first, then daily_inventory rows
 * in ascending date order. Every state change happens inside one transaction with its inventory change.
 */
@Service
public class BookingService {
    private static final int MAX_NIGHTS = 365;

    private final BookingRepository bookings;
    private final BookingNightRepository nights;
    private final HotelRepository hotels;
    private final RoomTypeRepository roomTypes;
    private final RoomUnitRepository units;
    private final InventoryService inventory;
    private final RateService rates;
    private final NotificationService notifications;
    private final JdbcTemplate jdbc;
    private final EntityManager em;
    private final Clock clock;

    /**
     * @param bookings      booking data access
     * @param nights        nightly breakdown data access
     * @param hotels        hotel data access
     * @param roomTypes     room type data access
     * @param units         room unit data access
     * @param inventory     inventory locking service
     * @param rates         pricing service
     * @param notifications email service
     * @param jdbc          JDBC access for sequence and overlap queries
     * @param em            entity manager, used to refresh locked rows
     * @param clock         time source
     */
    public BookingService(BookingRepository bookings, BookingNightRepository nights, HotelRepository hotels,
            RoomTypeRepository roomTypes, RoomUnitRepository units, InventoryService inventory, RateService rates,
            NotificationService notifications, JdbcTemplate jdbc, EntityManager em, Clock clock) {
        this.bookings = bookings;
        this.nights = nights;
        this.hotels = hotels;
        this.roomTypes = roomTypes;
        this.units = units;
        this.inventory = inventory;
        this.rates = rates;
        this.notifications = notifications;
        this.jdbc = jdbc;
        this.em = em;
        this.clock = clock;
    }

    /**
     * Atomically holds rooms for an online checkout.
     *
     * @param hotel the hotel resolved from the widget key
     * @param req   stay and guest details
     * @return reference, guest token, expiry and price
     * @throws RoomUnavailableException if any night is sold out or closed (HTTP 409)
     */
    @Transactional
    public HoldResponse hold(Hotel hotel, HoldRequest req) {
        validateDates(req.checkIn(), req.checkOut());
        if (req.checkIn().isBefore(LocalDate.now(clock.withZone(ZoneId.of(hotel.getTimezone()))))) {
            throw ApiException.badRequest("checkIn cannot be in the past");
        }
        BookingSource source = req.source() == null ? BookingSource.DIRECT_WIDGET : req.source();
        if (source != BookingSource.DIRECT_WIDGET && source != BookingSource.DIRECT_LINK) {
            throw ApiException.badRequest("source must be DIRECT_WIDGET or DIRECT_LINK");
        }
        RoomType type = activeType(hotel.getId(), req.roomTypeId());
        if (req.adults() > type.getMaxAdults() * req.roomsCount() || req.children() > type.getMaxChildren() * req.roomsCount()) {
            throw ApiException.badRequest("Guest count exceeds the capacity of the selected rooms");
        }
        inventory.reserve(type, req.checkIn(), req.checkOut(), req.roomsCount(), HELD);
        RateService.Quote quote = rates.quote(hotel, type, req.checkIn(), req.checkOut(), req.roomsCount());

        String token = Tokens.random("bt_");
        Booking b = newBooking(hotel, type, source, req.checkIn(), req.checkOut(), req.roomsCount(), quote);
        b.setStatus(BookingStatus.PENDING_PAYMENT);
        b.setGuestTokenHash(Tokens.sha256(token));
        b.setHoldExpiresAt(clock.instant().plus(hotel.getHoldTtlMinutes(), ChronoUnit.MINUTES));
        b.setAdults(req.adults());
        b.setChildren(req.children());
        b.setGuestName(req.guestName());
        b.setGuestEmail(req.guestEmail());
        b.setGuestPhone(req.guestPhone());
        b.setGuestCountry(req.guestCountry());
        b.setSpecialRequests(req.specialRequests());
        bookings.save(b);
        saveNights(b, quote.nights());
        return new HoldResponse(b.getBookingReference(), token, b.getHoldExpiresAt(), b.getCurrency(), quote,
                paymentOptions(hotel, quote.depositDueMinor()));
    }

    /**
     * Lists the ways a guest may complete a booking at this hotel.
     *
     * @param hotel           the hotel
     * @param depositDueMinor amount payable online
     * @return some of STRIPE, PAYSTACK, PAY_ON_ARRIVAL
     */
    public List<String> paymentOptions(Hotel hotel, long depositDueMinor) {
        if (depositDueMinor == 0) {
            return List.of("PAY_ON_ARRIVAL");
        }
        return switch (hotel.getPaymentMode()) {
            case STRIPE -> List.of("STRIPE");
            case PAYSTACK -> List.of("PAYSTACK");
            case STRIPE_OR_ARRIVAL -> List.of("STRIPE", "PAY_ON_ARRIVAL");
            case PAYSTACK_OR_ARRIVAL -> List.of("PAYSTACK", "PAY_ON_ARRIVAL");
            case PAY_ON_ARRIVAL -> List.of("PAY_ON_ARRIVAL");
        };
    }

    /**
     * Loads a booking on behalf of a guest, checking both the hotel and the guest's secret token.
     *
     * @param hotel     hotel resolved from the widget key
     * @param reference public booking reference
     * @param token     secret returned when the hold was created
     * @return the booking
     */
    public Booking findForGuest(Hotel hotel, String reference, String token) {
        return bookings.findByBookingReference(reference)
                .filter(b -> b.getHotelId().equals(hotel.getId()))
                .filter(b -> token != null && Tokens.safeEquals(b.getGuestTokenHash(), Tokens.sha256(token)))
                .orElseThrow(() -> ApiException.notFound("Booking"));
    }

    /**
     * Confirms a held booking without an online payment.
     *
     * @param hotel     hotel resolved from the widget key
     * @param reference public booking reference
     * @param token     guest token
     * @return the confirmed booking
     */
    @Transactional
    public Booking confirmPayOnArrival(Hotel hotel, String reference, String token) {
        UUID id = findForGuest(hotel, reference, token).getId();
        Booking b = lockBooking(id);
        if (!paymentOptions(hotel, b.getDepositDueMinor()).contains("PAY_ON_ARRIVAL")) {
            throw new ApiException(HttpStatus.FORBIDDEN, "This hotel requires online payment");
        }
        if (b.getStatus() == BookingStatus.CONFIRMED) {
            return b;
        }
        if (b.getStatus() != BookingStatus.PENDING_PAYMENT || !b.getHoldExpiresAt().isAfter(clock.instant())) {
            throw ApiException.conflict("This hold has expired or is no longer open. Please search again");
        }
        inventory.convertHoldToBooked(type(b), b.getCheckInDate(), b.getCheckOutDate(), b.getRoomsCount());
        b.setPaymentStatus(PaymentStatus.COLLECT_AT_PROPERTY);
        markConfirmed(b);
        return b;
    }

    /**
     * Applies a verified online payment to a booking, including payments that arrive after the hold expired.
     * <ul>
     *   <li>Hold still counted: held rooms become booked.</li>
     *   <li>Hold already released but rooms still free: the booking is re-confirmed.</li>
     *   <li>Rooms gone, or booking cancelled: flagged NEEDS_REFUND_OR_REASSIGN and the hotel is alerted.</li>
     * </ul>
     *
     * @param bookingId   booking being paid
     * @param amountMinor verified amount received
     * @return true if the booking could not be honoured and the payment is a refund candidate
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean applyPayment(UUID bookingId, long amountMinor) {
        Booking b = lockBooking(bookingId);
        b.setAmountPaidMinor(b.getAmountPaidMinor() + amountMinor);
        switch (b.getStatus()) {
            case PENDING_PAYMENT -> {
                inventory.convertHoldToBooked(type(b), b.getCheckInDate(), b.getCheckOutDate(), b.getRoomsCount());
                markConfirmed(b);
            }
            case EXPIRED -> {
                RoomType type = type(b);
                var locked = inventory.lock(type, b.getCheckInDate(), b.getCheckOutDate());
                if (inventory.hasCapacity(locked, b.getCheckInDate(), b.getCheckOutDate(), b.getRoomsCount())) {
                    inventory.add(type, b.getCheckInDate(), b.getCheckOutDate(), b.getRoomsCount(), BOOKED);
                    markConfirmed(b);
                } else {
                    flag(b, "Payment arrived after the hold expired and the rooms have been sold");
                }
            }
            case CANCELLED, NO_SHOW -> flag(b, "Payment arrived for a booking that is " + b.getStatus());
            case NEEDS_REFUND_OR_REASSIGN -> flag(b, "Another payment arrived for a booking already awaiting review");
            case CONFIRMED, CHECKED_IN, CHECKED_OUT -> {
                if (b.getAmountPaidMinor() > b.getTotalMinor()) {
                    notifications.alertHotel(b.getHotelId(), "POSSIBLE_DUPLICATE_PAYMENT",
                            b.getBookingReference() + " has been paid more than its total. Check for a duplicate charge.");
                }
            }
        }
        b.setPaymentStatus(b.getAmountPaidMinor() >= b.getTotalMinor() ? PaymentStatus.PAID : PaymentStatus.DEPOSIT_PAID);
        return b.getStatus() == BookingStatus.NEEDS_REFUND_OR_REASSIGN;
    }

    /**
     * Expires one unpaid hold and gives its rooms back. Safe to call for a booking that has since changed.
     *
     * @param bookingId booking to expire
     * @return true if the booking was expired by this call
     */
    @Transactional
    public boolean expireHold(UUID bookingId) {
        Booking b = lockBooking(bookingId);
        if (b.getStatus() != BookingStatus.PENDING_PAYMENT || b.getHoldExpiresAt().isAfter(clock.instant())) {
            return false;
        }
        inventory.release(type(b), b.getCheckInDate(), b.getCheckOutDate(), b.getRoomsCount(), HELD);
        b.setStatus(BookingStatus.EXPIRED);
        return true;
    }

    /**
     * Records a walk-in or phone booking, confirmed immediately.
     *
     * @param hotelId hotel id
     * @param req     stay and guest details
     * @return the confirmed booking
     */
    @Transactional
    public Booking walkIn(UUID hotelId, WalkInRequest req) {
        validateDates(req.checkIn(), req.checkOut());
        BookingSource source = req.source() == null ? BookingSource.WALK_IN : req.source();
        if (source != BookingSource.WALK_IN && source != BookingSource.PHONE) {
            throw ApiException.badRequest("source must be WALK_IN or PHONE");
        }
        Hotel hotel = hotels.findById(hotelId).orElseThrow(() -> ApiException.notFound("Hotel"));
        RoomType type = activeType(hotelId, req.roomTypeId());
        inventory.reserve(type, req.checkIn(), req.checkOut(), req.roomsCount(), BOOKED);
        RateService.Quote quote = rates.quote(hotel, type, req.checkIn(), req.checkOut(), req.roomsCount());
        Booking b = newBooking(hotel, type, source, req.checkIn(), req.checkOut(), req.roomsCount(), quote);
        b.setAdults(req.adults());
        b.setChildren(req.children());
        b.setGuestName(req.guestName());
        b.setGuestEmail(req.guestEmail());
        b.setGuestPhone(req.guestPhone());
        b.setSpecialRequests(req.specialRequests());
        b.setPaymentStatus(PaymentStatus.COLLECT_AT_PROPERTY);
        b.setStatus(BookingStatus.CONFIRMED);
        b.setConfirmedAt(clock.instant());
        b.setRoomUnitId(findFreeUnit(b));
        bookings.save(b);
        saveNights(b, quote.nights());
        return b;
    }

    /**
     * Performs a staff action on a booking, enforcing valid state transitions.
     *
     * @param hotelId   hotel id from the path
     * @param bookingId booking id
     * @param req       the action and its arguments
     * @return the updated booking
     */
    @Transactional
    public Booking updateStatus(UUID hotelId, UUID bookingId, StatusUpdateRequest req) {
        Booking b = lockBooking(bookingId);
        if (!b.getHotelId().equals(hotelId)) {
            throw ApiException.notFound("Booking");
        }
        BookingStatus s = b.getStatus();
        switch (req.action()) {
            case ASSIGN_UNIT -> {
                require(s == BookingStatus.CONFIRMED || s == BookingStatus.CHECKED_IN, s);
                if (req.roomUnitId() == null) {
                    throw ApiException.badRequest("roomUnitId is required");
                }
                assign(b, req.roomUnitId());
            }
            case CHECK_IN -> {
                require(s == BookingStatus.CONFIRMED, s);
                if (req.roomUnitId() != null) {
                    assign(b, req.roomUnitId());
                }
                b.setStatus(BookingStatus.CHECKED_IN);
            }
            case CHECK_OUT -> {
                require(s == BookingStatus.CHECKED_IN, s);
                b.setStatus(BookingStatus.CHECKED_OUT);
            }
            case CANCEL -> {
                require(s == BookingStatus.PENDING_PAYMENT || s == BookingStatus.CONFIRMED
                        || s == BookingStatus.NEEDS_REFUND_OR_REASSIGN, s);
                cancel(b, req.reason());
            }
            case NO_SHOW -> {
                require(s == BookingStatus.CONFIRMED, s);
                releaseInventory(b);
                b.setStatus(BookingStatus.NO_SHOW);
            }
            case MARK_PAID -> {
                require(s == BookingStatus.CONFIRMED || s == BookingStatus.CHECKED_IN || s == BookingStatus.CHECKED_OUT, s);
                b.setAmountPaidMinor(b.getTotalMinor());
                b.setPaymentStatus(PaymentStatus.PAID);
            }
        }
        return b;
    }

    /**
     * Searches a hotel's bookings. All filters are optional.
     *
     * @param hotelId  hotel id
     * @param status   only this status
     * @param source   only this source
     * @param from     only stays ending after this date
     * @param to       only stays starting on or before this date
     * @param q        text matched against reference, guest name and guest email
     * @param pageable page and sort
     * @return one page of bookings
     */
    public Page<Booking> search(UUID hotelId, BookingStatus status, BookingSource source,
                                LocalDate from, LocalDate to, String q, Pageable pageable) {
        Specification<Booking> spec = (root, query, cb) -> {
            List<Predicate> p = new ArrayList<>();
            p.add(cb.equal(root.get("hotelId"), hotelId));
            if (status != null) p.add(cb.equal(root.get("status"), status));
            if (source != null) p.add(cb.equal(root.get("source"), source));
            if (from != null) p.add(cb.greaterThan(root.<LocalDate>get("checkOutDate"), from));
            if (to != null) p.add(cb.lessThanOrEqualTo(root.<LocalDate>get("checkInDate"), to));
            if (q != null && !q.isBlank()) {
                String like = "%" + q.toLowerCase(Locale.ROOT) + "%";
                p.add(cb.or(cb.like(cb.lower(root.<String>get("bookingReference")), like),
                        cb.like(cb.lower(root.<String>get("guestName")), like),
                        cb.like(cb.lower(root.<String>get("guestEmail")), like)));
            }
            return cb.and(p.toArray(new Predicate[0]));
        };
        return bookings.findAll(spec, pageable);
    }

    /**
     * Cancels a booking that the caller has already locked, releasing whatever inventory it holds.
     *
     * @param b      locked booking
     * @param reason free-text reason, may be null
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public void cancel(Booking b, String reason) {
        releaseInventory(b);
        b.setStatus(BookingStatus.CANCELLED);
        b.setCancelledAt(clock.instant());
        b.setCancellationReason(reason);
    }

    /**
     * Gives back the inventory a booking currently occupies. PENDING_PAYMENT occupies held rooms,
     * CONFIRMED occupies booked rooms, other states occupy nothing here.
     *
     * @param b locked booking, still in its old status
     */
    private void releaseInventory(Booking b) {
        if (b.getStatus() == BookingStatus.PENDING_PAYMENT) {
            inventory.release(type(b), b.getCheckInDate(), b.getCheckOutDate(), b.getRoomsCount(), HELD);
        } else if (b.getStatus() == BookingStatus.CONFIRMED) {
            inventory.release(type(b), b.getCheckInDate(), b.getCheckOutDate(), b.getRoomsCount(), BOOKED);
        }
    }

    /**
     * Loads and row-locks a booking, refreshing any copy already held in the persistence context.
     *
     * @param id booking id
     * @return the locked, up-to-date booking
     */
    private Booking lockBooking(UUID id) {
        Booking b = bookings.findByIdForUpdate(id).orElseThrow(() -> ApiException.notFound("Booking"));
        em.refresh(b);
        return b;
    }

    /**
     * Moves a locked booking to CONFIRMED, assigns a room if one is obvious, and queues the guest email.
     *
     * @param b locked booking
     */
    private void markConfirmed(Booking b) {
        b.setStatus(BookingStatus.CONFIRMED);
        b.setConfirmedAt(clock.instant());
        b.setHoldExpiresAt(null);
        b.setRoomUnitId(findFreeUnit(b));
        notifications.bookingConfirmed(b);
    }

    /**
     * Flags a paid booking that cannot be honoured and alerts the hotel.
     *
     * @param b      locked booking
     * @param detail explanation for the hotel
     */
    private void flag(Booking b, String detail) {
        b.setStatus(BookingStatus.NEEDS_REFUND_OR_REASSIGN);
        notifications.alertHotel(b.getHotelId(), "NEEDS_REFUND_OR_REASSIGN", b.getBookingReference() + ": " + detail);
    }

    /**
     * Picks a physical room for a single-room booking, if one is free for the whole stay.
     * Callers hold the inventory locks for these dates, which serialises competing assignments.
     *
     * @param b the booking
     * @return a unit id, or null for multi-room bookings or when no single unit is free
     */
    private UUID findFreeUnit(Booking b) {
        if (b.getRoomsCount() != 1) {
            return null;
        }
        return units.findByRoomTypeIdOrderByUnitCodeAsc(b.getRoomTypeId()).stream()
                .filter(u -> u.getStatus() == UnitStatus.AVAILABLE)
                .map(RoomUnit::getId)
                .filter(u -> isUnitFree(u, b.getCheckInDate(), b.getCheckOutDate(), b.getId()))
                .findFirst().orElse(null);
    }

    /**
     * @param unitId  physical room
     * @param from    first night, inclusive
     * @param to      end of range, exclusive
     * @param ignore  booking to leave out of the check, may be null
     * @return true if no active booking, manual block or applied OTA block uses the unit in that range
     */
    private boolean isUnitFree(UUID unitId, LocalDate from, LocalDate to, UUID ignore) {
        Boolean busy = jdbc.queryForObject("""
                SELECT EXISTS (SELECT 1 FROM bookings WHERE room_unit_id = ? AND id IS DISTINCT FROM ?::uuid
                               AND status IN ('CONFIRMED','CHECKED_IN') AND check_in_date < ? AND check_out_date > ?)
                    OR EXISTS (SELECT 1 FROM inventory_blocks WHERE room_unit_id = ? AND start_date < ? AND end_date > ?)
                    OR EXISTS (SELECT 1 FROM external_calendar_blocks e, unnest(e.applied_dates) d
                               WHERE e.room_unit_id = ? AND d >= ? AND d < ?)
                """, Boolean.class,
                unitId, ignore == null ? null : ignore.toString(), Date.valueOf(to), Date.valueOf(from),
                unitId, Date.valueOf(to), Date.valueOf(from),
                unitId, Date.valueOf(from), Date.valueOf(to));
        return !Boolean.TRUE.equals(busy);
    }

    /**
     * Assigns a specific physical room to a booking after checking it is suitable and free.
     *
     * @param b      locked booking
     * @param unitId requested unit
     */
    private void assign(Booking b, UUID unitId) {
        RoomUnit unit = units.findByIdAndHotelId(unitId, b.getHotelId()).orElseThrow(() -> ApiException.notFound("Room unit"));
        if (!unit.getRoomTypeId().equals(b.getRoomTypeId()) || unit.getStatus() != UnitStatus.AVAILABLE) {
            throw ApiException.conflict("That unit is not an available room of the booked type");
        }
        inventory.lock(type(b), b.getCheckInDate(), b.getCheckOutDate());
        if (!isUnitFree(unitId, b.getCheckInDate(), b.getCheckOutDate(), b.getId())) {
            throw ApiException.conflict("That unit is already occupied for part of this stay");
        }
        b.setRoomUnitId(unitId);
    }

    /**
     * Builds an unsaved booking with reference, dates and money filled in.
     *
     * @param hotel  the hotel
     * @param type   the room type
     * @param source booking source
     * @param from   check-in
     * @param to     check-out
     * @param rooms  number of rooms
     * @param quote  calculated price
     * @return a new booking entity
     */
    private Booking newBooking(Hotel hotel, RoomType type, BookingSource source,
                               LocalDate from, LocalDate to, int rooms, RateService.Quote quote) {
        Booking b = new Booking();
        b.setHotelId(hotel.getId());
        b.setRoomTypeId(type.getId());
        b.setSource(source);
        b.setBookingReference(nextReference());
        b.setCheckInDate(from);
        b.setCheckOutDate(to);
        b.setNights((int) ChronoUnit.DAYS.between(from, to));
        b.setRoomsCount(rooms);
        b.setCurrency(hotel.getCurrency());
        b.setSubtotalMinor(quote.subtotalMinor());
        b.setTaxMinor(quote.taxMinor());
        b.setTotalMinor(quote.totalMinor());
        b.setDepositDueMinor(quote.depositDueMinor());
        return b;
    }

    /**
     * @return the next human-readable reference, e.g. {@code TT-2026-000142}
     */
    public String nextReference() {
        Long n = jdbc.queryForObject("SELECT nextval('booking_reference_seq')", Long.class);
        int year = LocalDate.ofInstant(Instant.now(clock), ZoneId.of("UTC")).getYear();
        return String.format(Locale.ROOT, "TT-%d-%06d", year, n);
    }

    /**
     * Stores the per-night price breakdown used by analytics.
     *
     * @param b      saved booking
     * @param prices per-night price of one room
     */
    private void saveNights(Booking b, List<RateService.Night> prices) {
        nights.saveAll(prices.stream().map(p -> {
            BookingNight n = new BookingNight();
            n.setBookingId(b.getId());
            n.setHotelId(b.getHotelId());
            n.setRoomTypeId(b.getRoomTypeId());
            n.setStayDate(p.date());
            n.setRoomsCount(b.getRoomsCount());
            n.setNightlyRateMinor(p.rateMinor());
            return n;
        }).toList());
    }

    /**
     * @param hotelId    hotel id
     * @param roomTypeId room type id
     * @return the room type, if it belongs to the hotel and is on sale
     */
    private RoomType activeType(UUID hotelId, UUID roomTypeId) {
        return roomTypes.findByIdAndHotelId(roomTypeId, hotelId).filter(RoomType::isActive)
                .orElseThrow(() -> ApiException.notFound("Room type"));
    }

    /**
     * @param b a booking
     * @return the booking's room type
     */
    private RoomType type(Booking b) {
        return roomTypes.findById(b.getRoomTypeId()).orElseThrow(() -> ApiException.notFound("Room type"));
    }

    /**
     * @param from check-in
     * @param to   check-out
     */
    private void validateDates(LocalDate from, LocalDate to) {
        long n = ChronoUnit.DAYS.between(from, to);
        if (n < 1 || n > MAX_NIGHTS) {
            throw ApiException.badRequest("checkOut must be 1 to " + MAX_NIGHTS + " nights after checkIn");
        }
    }

    /**
     * @param allowed whether the transition is permitted
     * @param current the booking's current status, for the error message
     */
    private void require(boolean allowed, BookingStatus current) {
        if (!allowed) {
            throw ApiException.conflict("This action is not allowed while the booking is " + current);
        }
    }
}
