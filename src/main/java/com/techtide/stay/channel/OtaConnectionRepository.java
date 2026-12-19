package com.techtide.stay.channel;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;

/** Data access for {@link OtaConnection}. */
public interface OtaConnectionRepository extends JpaRepository<OtaConnection, UUID> {
    /**
     * @param id connection id
     * @return the connection, row-locked so two syncs of the same feed cannot interleave
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from OtaConnection c where c.id = :id")
    Optional<OtaConnection> findByIdForUpdate(UUID id);

    /**
     * @param id      connection id
     * @param hotelId owning hotel
     * @return the connection if it belongs to the hotel
     */
    Optional<OtaConnection> findByIdAndHotelId(UUID id, UUID hotelId);

    /**
     * @param hotelId owning hotel
     * @return all connections of the hotel
     */
    List<OtaConnection> findByHotelIdOrderByCreatedAtAsc(UUID hotelId);

    /**
     * @param mode sync mode
     * @return all enabled connections using that mode
     */
    List<OtaConnection> findBySyncModeAndIsEnabledTrue(SyncMode mode);

    /**
     * @param roomTypeId room type id
     * @param mode       sync mode
     * @return enabled connections of the room type using that mode
     */
    List<OtaConnection> findByRoomTypeIdAndSyncModeAndIsEnabledTrue(UUID roomTypeId, SyncMode mode);

    /**
     * @param propertyId external property id
     * @param roomId     external room id
     * @param mode       sync mode
     * @return enabled connections mapped to that external room
     */
    List<OtaConnection> findByExternalPropertyIdAndExternalRoomIdAndSyncModeAndIsEnabledTrue(
            String propertyId, String roomId, SyncMode mode);
}
