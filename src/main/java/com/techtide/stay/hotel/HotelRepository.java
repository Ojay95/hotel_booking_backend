package com.techtide.stay.hotel;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

/** Data access for {@link Hotel}. */
public interface HotelRepository extends JpaRepository<Hotel, UUID> {
    /**
     * @param key public widget key
     * @return the active hotel owning that key, if any
     */
    Optional<Hotel> findByWidgetPublicKeyAndIsActiveTrue(String key);

    /**
     * @param slug URL slug
     * @return true if a hotel already uses the slug
     */
    boolean existsBySlug(String slug);
}
