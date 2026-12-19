package com.techtide.stay.booking;

import com.techtide.stay.analytics.AnalyticsDtos.EventRequest;
import com.techtide.stay.analytics.AnalyticsService;
import com.techtide.stay.booking.BookingDtos.*;
import com.techtide.stay.common.ApiException;
import com.techtide.stay.common.RoomUnavailableException;
import com.techtide.stay.hotel.*;
import com.techtide.stay.inventory.DayInventory;
import com.techtide.stay.inventory.InventoryService;
import com.techtide.stay.inventory.RateService;
import com.techtide.stay.security.WidgetAuthFilter;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Public API used by the embeddable widget and the hosted booking page. The hotel is resolved from
 * the widget key by {@link WidgetAuthFilter} before any method here runs.
 */
@RestController
@RequestMapping("/api/public/widget/{widgetKey}")
@Tag(name = "Public: Widget")
public class PublicWidgetController {
    /** Branding and settings the widget needs to render. */
    public record WidgetConfig(String hotelName, Map<String, Object> brand, String currency, PaymentMode paymentMode,
            String stripePublishableKey, String paystackPublicKey, String checkInTime, String checkOutTime) {}

    /** One bookable room type in a search result. */
    public record RoomOffer(UUID roomTypeId, String name, String description, int maxAdults, int maxChildren,
            String bedConfig, Integer sizeSqm, List<String> amenities, List<String> images,
            int remaining, RateService.Quote quote) {}

    private final BookingService bookings;
    private final RoomTypeRepository roomTypes;
    private final InventoryService inventory;
    private final RateService rates;
    private final AnalyticsService analytics;
    private final Clock clock;

    /**
     * @param bookings  booking state machine
     * @param roomTypes room type data access
     * @param inventory inventory reads
     * @param rates     pricing service
     * @param analytics funnel event storage
     * @param clock     time source
     */
    public PublicWidgetController(BookingService bookings, RoomTypeRepository roomTypes, InventoryService inventory,
                                  RateService rates, AnalyticsService analytics, Clock clock) {
        this.bookings = bookings;
        this.roomTypes = roomTypes;
        this.inventory = inventory;
        this.rates = rates;
        this.analytics = analytics;
        this.clock = clock;
    }

    /**
     * @param widgetKey public key of the hotel (validated by the filter)
     * @param hotel     hotel resolved by the filter
     * @return branding and public settings
     */
    @GetMapping("/config")
    @Operation(summary = "Hotel branding, currency and payment configuration")
    public WidgetConfig config(@PathVariable String widgetKey,
            @RequestAttribute(WidgetAuthFilter.HOTEL_ATTRIBUTE) Hotel hotel) {
        return new WidgetConfig(hotel.getName(), hotel.getBrandConfig(), hotel.getCurrency(), hotel.getPaymentMode(),
                hotel.getStripePublishableKey(), hotel.getPaystackPublicKey(), hotel.getCheckInTime(), hotel.getCheckOutTime());
    }

    /**
     * Searches bookable room types for a stay. Results are advisory; the hold call is what reserves.
     *
     * @param widgetKey public key of the hotel
     * @param hotel     hotel resolved by the filter
     * @param checkIn   first night
     * @param checkOut  departure date
     * @param adults    number of adults
     * @param children  number of children
     * @return room types with at least one room free on every night, with prices
     */
    @GetMapping("/availability")
    @Operation(summary = "Search available room types with itemised prices")
    public List<RoomOffer> availability(@PathVariable String widgetKey,
            @RequestAttribute(WidgetAuthFilter.HOTEL_ATTRIBUTE) Hotel hotel,
            @RequestParam LocalDate checkIn, @RequestParam LocalDate checkOut,
            @RequestParam(defaultValue = "2") int adults, @RequestParam(defaultValue = "0") int children) {
        long nights = ChronoUnit.DAYS.between(checkIn, checkOut);
        if (nights < 1 || nights > 365 || checkIn.isBefore(LocalDate.now(clock.withZone(ZoneId.of(hotel.getTimezone()))))) {
            throw ApiException.badRequest("checkIn must not be in the past and checkOut must be 1 to 365 nights later");
        }
        List<RoomOffer> offers = new ArrayList<>();
        for (RoomType t : roomTypes.findByHotelIdOrderBySortOrderAscNameAsc(hotel.getId())) {
            if (!t.isActive() || t.getMaxAdults() < adults || t.getMaxChildren() < children) {
                continue;
            }
            Map<LocalDate, DayInventory> rows = inventory.read(t.getId(), checkIn, checkOut);
            int remaining = checkIn.datesUntil(checkOut)
                    .mapToInt(d -> rows.containsKey(d) ? rows.get(d).available() : t.getTotalUnits()).min().orElse(0);
            if (remaining < 1) {
                continue;
            }
            try {
                offers.add(new RoomOffer(t.getId(), t.getName(), t.getDescription(), t.getMaxAdults(), t.getMaxChildren(),
                        t.getBedConfig(), t.getSizeSqm(), t.getAmenities(), t.getImages(), remaining,
                        rates.quote(hotel, t, checkIn, checkOut, 1)));
            } catch (RoomUnavailableException closedOrTooShort) {
                // Stop-sell or minimum-stay rule: simply not offered for these dates.
            }
        }
        return offers;
    }

    /**
     * @param widgetKey public key of the hotel
     * @param hotel     hotel resolved by the filter
     * @param req       stay and guest details
     * @return reference, guest token, hold expiry and price
     */
    @PostMapping("/bookings/hold")
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Atomically hold rooms for checkout (409 if unavailable)")
    public HoldResponse hold(@PathVariable String widgetKey,
            @RequestAttribute(WidgetAuthFilter.HOTEL_ATTRIBUTE) Hotel hotel, @Valid @RequestBody HoldRequest req) {
        return bookings.hold(hotel, req);
    }

    /**
     * @param widgetKey        public key of the hotel
     * @param hotel            hotel resolved by the filter
     * @param bookingReference reference returned by the hold call
     * @param token            guest token returned by the hold call
     * @return the confirmed booking
     */
    @PostMapping("/bookings/{bookingReference}/confirm-pay-on-arrival")
    @Operation(summary = "Confirm a held booking to be paid at the property")
    public GuestBookingView confirmPayOnArrival(@PathVariable String widgetKey,
            @RequestAttribute(WidgetAuthFilter.HOTEL_ATTRIBUTE) Hotel hotel,
            @PathVariable String bookingReference, @RequestHeader("X-Booking-Token") String token) {
        return GuestBookingView.of(bookings.confirmPayOnArrival(hotel, bookingReference, token));
    }

    /**
     * @param widgetKey        public key of the hotel
     * @param hotel            hotel resolved by the filter
     * @param bookingReference reference returned by the hold call
     * @param token            guest token returned by the hold call
     * @return the guest's view of the booking
     */
    @GetMapping("/bookings/{bookingReference}")
    @Operation(summary = "Guest booking lookup (needs the X-Booking-Token from the hold response)")
    public GuestBookingView lookup(@PathVariable String widgetKey,
            @RequestAttribute(WidgetAuthFilter.HOTEL_ATTRIBUTE) Hotel hotel,
            @PathVariable String bookingReference, @RequestHeader("X-Booking-Token") String token) {
        return GuestBookingView.of(bookings.findForGuest(hotel, bookingReference, token));
    }

    /**
     * @param widgetKey public key of the hotel
     * @param hotel     hotel resolved by the filter
     * @param req       the funnel event
     */
    @PostMapping("/events")
    @ResponseStatus(HttpStatus.ACCEPTED)
    @Operation(summary = "Record a conversion funnel event")
    public void event(@PathVariable String widgetKey,
            @RequestAttribute(WidgetAuthFilter.HOTEL_ATTRIBUTE) Hotel hotel, @Valid @RequestBody EventRequest req) {
        analytics.record(hotel.getId(), req);
    }
}
