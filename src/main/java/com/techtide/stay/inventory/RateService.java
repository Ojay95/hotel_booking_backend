package com.techtide.stay.inventory;

import com.techtide.stay.common.RoomUnavailableException;
import com.techtide.stay.hotel.Hotel;
import com.techtide.stay.hotel.RateRule;
import com.techtide.stay.hotel.RateRuleRepository;
import com.techtide.stay.hotel.RoomType;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import org.springframework.stereotype.Service;

/** Resolves nightly prices, stop-sells and minimum stays from a room type and its rate rules. */
@Service
public class RateService {
    /**
     * Price of one room for one night.
     *
     * @param date      the night
     * @param rateMinor price in minor units
     */
    @Schema(name = "NightlyRate")
    public record Night(LocalDate date, long rateMinor) {}

    /**
     * A full price calculation.
     *
     * @param nights          per-night price of one room
     * @param subtotalMinor   all nights times all rooms
     * @param taxMinor        tax on the subtotal
     * @param totalMinor      subtotal plus tax
     * @param depositDueMinor amount payable online now
     */
    @Schema(name = "Quote")
    public record Quote(List<Night> nights, long subtotalMinor, long taxMinor, long totalMinor, long depositDueMinor) {}

    private final RateRuleRepository rules;

    /** @param rules rate rule data access */
    public RateService(RateRuleRepository rules) {
        this.rules = rules;
    }

    /**
     * Prices a stay and enforces stop-sell and minimum-stay rules.
     *
     * @param hotel hotel supplying tax and deposit settings
     * @param type  room type being priced
     * @param from  check-in date
     * @param to    check-out date (not charged)
     * @param rooms number of rooms
     * @return the itemised quote
     * @throws RoomUnavailableException if a night is closed or the stay is shorter than the minimum
     */
    public Quote quote(Hotel hotel, RoomType type, LocalDate from, LocalDate to, int rooms) {
        List<RateRule> applicable = rules.findByRoomTypeIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
                type.getId(), to.minusDays(1), from);
        List<Night> nights = new ArrayList<>();
        long perRoom = 0;
        int minNights = 1;
        for (LocalDate d = from; d.isBefore(to); d = d.plusDays(1)) {
            LocalDate night = d;
            List<RateRule> matching = applicable.stream().filter(r -> matches(r, night)).toList();
            if (matching.stream().anyMatch(RateRule::isClosed)) {
                throw new RoomUnavailableException(type.getName() + " is closed for sale on " + night);
            }
            for (RateRule r : matching) {
                minNights = Math.max(minNights, r.getMinNights());
            }
            long rate = effectiveRate(type, matching, night);
            nights.add(new Night(night, rate));
            perRoom = Math.addExact(perRoom, rate);
        }
        if (nights.size() < minNights) {
            throw new RoomUnavailableException(type.getName() + " requires a minimum stay of " + minNights + " nights");
        }
        long subtotal = Math.multiplyExact(perRoom, (long) rooms);
        long tax = percentOf(subtotal, hotel.getTaxPercent());
        long total = subtotal + tax;
        return new Quote(nights, subtotal, tax, total, percentOf(total, BigDecimal.valueOf(hotel.getDepositPercent())));
    }

    /**
     * Finds the price of one night: the highest-priority matching rule that sets a price, else the base rate.
     *
     * @param type       room type
     * @param candidates rules that might apply
     * @param night      the night being priced
     * @return price in minor units
     */
    public long effectiveRate(RoomType type, List<RateRule> candidates, LocalDate night) {
        return candidates.stream()
                .filter(r -> matches(r, night) && r.getOverrideRateMinor() != null)
                .max(Comparator.comparingInt(RateRule::getPriority))
                .map(RateRule::getOverrideRateMinor)
                .orElse(type.getBaseNightlyRateMinor());
    }

    /**
     * @param rule  a rate rule
     * @param night a night
     * @return true if the night is inside the rule's dates (inclusive) and on one of its weekdays
     */
    private boolean matches(RateRule rule, LocalDate night) {
        return !night.isBefore(rule.getStartDate()) && !night.isAfter(rule.getEndDate())
                && Arrays.asList(rule.getDaysOfWeek()).contains((short) night.getDayOfWeek().getValue());
    }

    /**
     * @param amountMinor amount in minor units
     * @param percent     percentage, e.g. 7.50
     * @return that percentage of the amount, rounded half-up to a whole minor unit
     */
    public static long percentOf(long amountMinor, BigDecimal percent) {
        return BigDecimal.valueOf(amountMinor).multiply(percent)
                .divide(BigDecimal.valueOf(100), 0, RoundingMode.HALF_UP).longValueExact();
    }
}
