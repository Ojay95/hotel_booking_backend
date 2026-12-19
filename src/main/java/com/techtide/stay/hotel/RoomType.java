package com.techtide.stay.hotel;

import com.techtide.stay.booking.*;
import com.techtide.stay.channel.*;
import com.techtide.stay.hotel.*;
import com.techtide.stay.payment.*;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.*;
import java.util.*;

import jakarta.persistence.Table;
import org.hibernate.annotations.*;
import org.hibernate.type.SqlTypes;

/** A sellable category of room, e.g. Deluxe Double. Maps the {@code room_types} table. */
@Entity
@Table(name = "room_types")
public class RoomType {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "hotel_id")
    private UUID hotelId;

    @Column(name = "name")
    private String name;

    @Column(name = "slug")
    private String slug;

    @Column(name = "description")
    private String description;

    @Column(name = "max_adults")
    private int maxAdults = 2;

    @Column(name = "max_children")
    private int maxChildren;

    @Column(name = "bed_config")
    private String bedConfig;

    @Column(name = "size_sqm")
    private Integer sizeSqm;

    @Column(name = "base_nightly_rate_minor")
    private long baseNightlyRateMinor;

    @Column(name = "total_units")
    private int totalUnits = 1;

    @Column(name = "amenities")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> amenities = new ArrayList<>();

    @Column(name = "images")
    @JdbcTypeCode(SqlTypes.JSON)
    private List<String> images = new ArrayList<>();

    @Column(name = "sort_order")
    private int sortOrder;

    @Column(name = "is_active")
    private boolean isActive = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** @return the id */
    public UUID getId() { return id; }

    /** @return the hotel id */
    public UUID getHotelId() { return hotelId; }

    /** @param hotelId the hotel id to set */
    public void setHotelId(UUID hotelId) { this.hotelId = hotelId; }

    /** @return the name */
    public String getName() { return name; }

    /** @param name the name to set */
    public void setName(String name) { this.name = name; }

    /** @return the slug */
    public String getSlug() { return slug; }

    /** @param slug the slug to set */
    public void setSlug(String slug) { this.slug = slug; }

    /** @return the description */
    public String getDescription() { return description; }

    /** @param description the description to set */
    public void setDescription(String description) { this.description = description; }

    /** @return the max adults */
    public int getMaxAdults() { return maxAdults; }

    /** @param maxAdults the max adults to set */
    public void setMaxAdults(int maxAdults) { this.maxAdults = maxAdults; }

    /** @return the max children */
    public int getMaxChildren() { return maxChildren; }

    /** @param maxChildren the max children to set */
    public void setMaxChildren(int maxChildren) { this.maxChildren = maxChildren; }

    /** @return the bed config */
    public String getBedConfig() { return bedConfig; }

    /** @param bedConfig the bed config to set */
    public void setBedConfig(String bedConfig) { this.bedConfig = bedConfig; }

    /** @return the size sqm */
    public Integer getSizeSqm() { return sizeSqm; }

    /** @param sizeSqm the size sqm to set */
    public void setSizeSqm(Integer sizeSqm) { this.sizeSqm = sizeSqm; }

    /** @return the base nightly rate minor */
    public long getBaseNightlyRateMinor() { return baseNightlyRateMinor; }

    /** @param baseNightlyRateMinor the base nightly rate minor to set */
    public void setBaseNightlyRateMinor(long baseNightlyRateMinor) { this.baseNightlyRateMinor = baseNightlyRateMinor; }

    /** @return the total units */
    public int getTotalUnits() { return totalUnits; }

    /** @param totalUnits the total units to set */
    public void setTotalUnits(int totalUnits) { this.totalUnits = totalUnits; }

    /** @return the amenities */
    public List<String> getAmenities() { return amenities; }

    /** @param amenities the amenities to set */
    public void setAmenities(List<String> amenities) { this.amenities = amenities; }

    /** @return the images */
    public List<String> getImages() { return images; }

    /** @param images the images to set */
    public void setImages(List<String> images) { this.images = images; }

    /** @return the sort order */
    public int getSortOrder() { return sortOrder; }

    /** @param sortOrder the sort order to set */
    public void setSortOrder(int sortOrder) { this.sortOrder = sortOrder; }

    /** @return the is active */
    public boolean isActive() { return isActive; }

    /** @param isActive the is active to set */
    public void setActive(boolean isActive) { this.isActive = isActive; }

    /** @return the created at */
    public Instant getCreatedAt() { return createdAt; }

    /** @return the updated at */
    public Instant getUpdatedAt() { return updatedAt; }
}
