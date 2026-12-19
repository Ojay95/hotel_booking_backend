package com.techtide.stay.hotel;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Request and response bodies for hotel administration. No DTO here ever carries a secret key. */
public final class HotelDtos {
    /** Holder class, not instantiable. */
    private HotelDtos() {}

    /** A hotel as shown to its staff. */
    public record HotelView(UUID id, String name, String slug, String currency, String timezone, String countryCode,
            String addressLine, String city, String postcode, String contactEmail, String contactPhone,
            String widgetPublicKey, List<String> allowedOrigins, Map<String, Object> brandConfig,
            PaymentMode paymentMode, int depositPercent, BigDecimal taxPercent, int holdTtlMinutes,
            BigDecimal otaCommissionBaselinePercent, String checkInTime, String checkOutTime) {
        /**
         * @param h hotel entity
         * @return the staff view of the hotel, without secrets
         */
        public static HotelView of(Hotel h) {
            return new HotelView(h.getId(), h.getName(), h.getSlug(), h.getCurrency(), h.getTimezone(), h.getCountryCode(),
                    h.getAddressLine(), h.getCity(), h.getPostcode(), h.getContactEmail(), h.getContactPhone(),
                    h.getWidgetPublicKey(), h.getAllowedOrigins(), h.getBrandConfig(), h.getPaymentMode(),
                    h.getDepositPercent(), h.getTaxPercent(), h.getHoldTtlMinutes(),
                    h.getOtaCommissionBaselinePercent(), h.getCheckInTime(), h.getCheckOutTime());
        }
    }

    /** Partial update of a hotel. Fields left null are not changed. */
    public record HotelPatch(@Size(min = 1, max = 255) String name, @Pattern(regexp = "[A-Z]{3}") String currency,
            String timezone, @Pattern(regexp = "[A-Z]{2}") String countryCode, String addressLine, String city, String postcode,
            @Email String contactEmail, String contactPhone, List<String> allowedOrigins, Map<String, Object> brandConfig,
            @DecimalMin("0") @DecimalMax("999.99") BigDecimal taxPercent, @Min(1) @Max(1440) Integer holdTtlMinutes,
            @DecimalMin("0") @DecimalMax("100") BigDecimal otaCommissionBaselinePercent,
            String checkInTime, String checkOutTime,
            @Schema(description = "Set to true to replace the widget public key. The old key stops working immediately.") Boolean rotateWidgetKey) {}

    /** Payment configuration. Null keys are left unchanged; an empty string removes a stored key. */
    public record PaymentSettingsRequest(@NotNull PaymentMode paymentMode, @Min(0) @Max(100) Integer depositPercent,
            String stripePublishableKey, String stripeSecretKey, String stripeWebhookSecret,
            String paystackPublicKey, String paystackSecretKey) {}

    /** Payment configuration as returned to clients: secrets are reduced to booleans. */
    public record PaymentSettingsView(PaymentMode paymentMode, int depositPercent, String stripePublishableKey,
            boolean stripeSecretConfigured, boolean stripeWebhookSecretConfigured,
            String paystackPublicKey, boolean paystackSecretConfigured,
            String stripeWebhookUrl, String paystackWebhookUrl) {}

    /** Create or replace a room type. */
    public record RoomTypeRequest(@NotBlank @Size(max = 255) String name,
            @NotBlank @Size(max = 120) @Pattern(regexp = "[a-z0-9-]+") String slug, String description,
            @Min(1) int maxAdults, @Min(0) int maxChildren, @Size(max = 120) String bedConfig, Integer sizeSqm,
            @Min(0) long baseNightlyRateMinor, @Min(1) int totalUnits, List<String> amenities, List<String> images,
            int sortOrder, Boolean isActive) {}

    /** A room type as returned by the API. */
    public record RoomTypeView(UUID id, String name, String slug, String description, int maxAdults, int maxChildren,
            String bedConfig, Integer sizeSqm, long baseNightlyRateMinor, int totalUnits, List<String> amenities,
            List<String> images, int sortOrder, boolean isActive) {
        /**
         * @param t room type entity
         * @return the API view of the room type
         */
        public static RoomTypeView of(RoomType t) {
            return new RoomTypeView(t.getId(), t.getName(), t.getSlug(), t.getDescription(), t.getMaxAdults(),
                    t.getMaxChildren(), t.getBedConfig(), t.getSizeSqm(), t.getBaseNightlyRateMinor(), t.getTotalUnits(),
                    t.getAmenities(), t.getImages(), t.getSortOrder(), t.isActive());
        }
    }

    /** Create or replace a physical room. */
    public record RoomUnitRequest(@NotBlank @Size(max = 64) String unitCode, @Size(max = 32) String floor, UnitStatus status) {}

    /** A physical room as returned by the API. */
    public record RoomUnitView(UUID id, UUID roomTypeId, String unitCode, String floor, UnitStatus status, String icalExportUrl) {}

    /** Create or replace a rate rule. */
    public record RateRuleRequest(@NotNull UUID roomTypeId, @NotBlank @Size(max = 120) String name,
            @NotNull LocalDate startDate, @NotNull LocalDate endDate,
            @Schema(description = "ISO weekdays, 1=Monday to 7=Sunday. Defaults to all.") List<@Min(1) @Max(7) Short> daysOfWeek,
            @Min(0) Long overrideRateMinor, @Min(1) Integer minNights, Boolean isClosed, Integer priority) {}

    /** A rate rule as returned by the API. */
    public record RateRuleView(UUID id, UUID roomTypeId, String name, LocalDate startDate, LocalDate endDate,
            List<Short> daysOfWeek, Long overrideRateMinor, int minNights, boolean isClosed, int priority) {
        /**
         * @param r rate rule entity
         * @return the API view of the rule
         */
        public static RateRuleView of(RateRule r) {
            return new RateRuleView(r.getId(), r.getRoomTypeId(), r.getName(), r.getStartDate(), r.getEndDate(),
                    List.of(r.getDaysOfWeek()), r.getOverrideRateMinor(), r.getMinNights(), r.isClosed(), r.getPriority());
        }
    }

    /** One night in the admin calendar. */
    public record CalendarDay(LocalDate date, int totalSellable, int available, int booked, int held, int blocked, long effectiveRateMinor) {}

    /** One room type's row in the admin calendar. */
    public record CalendarRoomType(UUID roomTypeId, String name, List<CalendarDay> days) {}

    /** Request to take rooms off sale manually. */
    public record BlockRequest(@NotNull UUID roomTypeId,
            @Schema(description = "Optional: block one specific physical room") UUID roomUnitId,
            @NotNull LocalDate startDate,
            @NotNull @Schema(description = "Exclusive, like a check-out date") LocalDate endDate,
            @Min(1) int roomsCount, @Size(max = 255) String reason) {}

    /** A manual block as returned by the API. */
    public record BlockView(UUID id, UUID roomTypeId, UUID roomUnitId, LocalDate startDate, LocalDate endDate, int roomsCount, String reason) {}
}
