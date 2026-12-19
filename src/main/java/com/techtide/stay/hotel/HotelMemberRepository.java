package com.techtide.stay.hotel;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Data access for {@link HotelMember}. */
public interface HotelMemberRepository extends JpaRepository<HotelMember, UUID> {
    /**
     * @param hotelId hotel id
     * @param userId  user id
     * @return the membership linking the two, if any
     */
    Optional<HotelMember> findByHotelIdAndUserId(UUID hotelId, UUID userId);

    /**
     * @param userId user id
     * @return every hotel membership of the user
     */
    List<HotelMember> findByUserId(UUID userId);
}
