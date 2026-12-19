package com.techtide.stay.hotel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Data access for {@link RoomUnit}. */
public interface RoomUnitRepository extends JpaRepository<RoomUnit, UUID> {
    /**
     * @param id      unit id
     * @param hotelId owning hotel
     * @return the unit if it belongs to the hotel
     */
    Optional<RoomUnit> findByIdAndHotelId(UUID id, UUID hotelId);

    /**
     * @param roomTypeId room type id
     * @return units of the room type, ordered by code for deterministic allocation
     */
    List<RoomUnit> findByRoomTypeIdOrderByUnitCodeAsc(UUID roomTypeId);

    /**
     * @param token secret iCal export token
     * @return the unit owning the token, if any
     */
    Optional<RoomUnit> findByIcalExportToken(UUID token);
}
