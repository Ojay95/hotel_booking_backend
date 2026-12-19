package com.techtide.stay.hotel;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Data access for {@link RateRule}. */
public interface RateRuleRepository extends JpaRepository<RateRule, UUID> {
    /**
     * @param id      rule id
     * @param hotelId owning hotel
     * @return the rule if it belongs to the hotel
     */
    Optional<RateRule> findByIdAndHotelId(UUID id, UUID hotelId);

    /**
     * @param hotelId owning hotel
     * @return all rules of the hotel, by start date
     */
    List<RateRule> findByHotelIdOrderByStartDateAsc(UUID hotelId);

    /**
     * @param roomTypeId room type id
     * @param last       last night of interest, inclusive
     * @param first      first night of interest, inclusive
     * @return rules whose date span overlaps [first, last]
     */
    List<RateRule> findByRoomTypeIdAndStartDateLessThanEqualAndEndDateGreaterThanEqual(
            UUID roomTypeId, LocalDate last, LocalDate first);
}
