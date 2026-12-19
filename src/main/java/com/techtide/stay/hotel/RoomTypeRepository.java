package com.techtide.stay.hotel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Data access for {@link RoomType}. Lookups are always scoped by hotel to keep tenants apart. */
public interface RoomTypeRepository extends JpaRepository<RoomType, UUID> {
    /**
     * @param id      room type id
     * @param hotelId owning hotel
     * @return the room type if it belongs to the hotel
     */
    Optional<RoomType> findByIdAndHotelId(UUID id, UUID hotelId);

    /**
     * @param hotelId owning hotel
     * @return all room types of the hotel in display order
     */
    List<RoomType> findByHotelIdOrderBySortOrderAscNameAsc(UUID hotelId);
}
