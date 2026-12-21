package com.techtide.stay.channel;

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

/** A link between a room type or unit and an external channel. Maps the {@code ota_connections} table. */
@Entity
@Table(name = "ota_connections")
public class OtaConnection {
    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "hotel_id")
    private UUID hotelId;

    @Column(name = "room_type_id")
    private UUID roomTypeId;

    @Column(name = "room_unit_id")
    private UUID roomUnitId;

    @Column(name = "channel")
    @Enumerated(EnumType.STRING)
    private Channel channel;

    @Column(name = "sync_mode")
    @Enumerated(EnumType.STRING)
    private SyncMode syncMode;

    @Column(name = "import_ical_url")
    private String importIcalUrl;

    @Column(name = "feed_url_encrypted")
    private String feedUrlEncrypted;

    @Column(name = "feed_url_hint")
    private String feedUrlHint;

    @Column(name = "provider")
    @Enumerated(EnumType.STRING)
    private ConnectivityProvider provider = ConnectivityProvider.ICAL;

    @Column(name = "external_property_id")
    private String externalPropertyId;

    @Column(name = "external_room_id")
    private String externalRoomId;

    @Column(name = "is_enabled")
    private boolean isEnabled = true;

    @Column(name = "last_synced_at")
    private Instant lastSyncedAt;

    @Column(name = "last_sync_status")
    @Enumerated(EnumType.STRING)
    private SyncStatus lastSyncStatus = SyncStatus.NEVER;

    @Column(name = "last_sync_error")
    private String lastSyncError;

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

    /** @return the room type id */
    public UUID getRoomTypeId() { return roomTypeId; }

    /** @param roomTypeId the room type id to set */
    public void setRoomTypeId(UUID roomTypeId) { this.roomTypeId = roomTypeId; }

    /** @return the room unit id */
    public UUID getRoomUnitId() { return roomUnitId; }

    /** @param roomUnitId the room unit id to set */
    public void setRoomUnitId(UUID roomUnitId) { this.roomUnitId = roomUnitId; }

    /** @return the channel */
    public Channel getChannel() { return channel; }

    /** @param channel the channel to set */
    public void setChannel(Channel channel) { this.channel = channel; }

    /** @return the sync mode */
    public SyncMode getSyncMode() { return syncMode; }

    /** @param syncMode the sync mode to set */
    public void setSyncMode(SyncMode syncMode) { this.syncMode = syncMode; }

    /** @return the import ical url */
    public String getImportIcalUrl() { return importIcalUrl; }

    /** @param importIcalUrl the import ical url to set */
    public void setImportIcalUrl(String importIcalUrl) { this.importIcalUrl = importIcalUrl; }

    /** @return the external property id */
    public String getExternalPropertyId() { return externalPropertyId; }

    /** @param externalPropertyId the external property id to set */
    public void setExternalPropertyId(String externalPropertyId) { this.externalPropertyId = externalPropertyId; }

    /** @return the external room id */
    public String getExternalRoomId() { return externalRoomId; }

    /** @param externalRoomId the external room id to set */
    public void setExternalRoomId(String externalRoomId) { this.externalRoomId = externalRoomId; }

    /** @return the is enabled */
    public boolean isEnabled() { return isEnabled; }

    /** @param isEnabled the is enabled to set */
    public void setEnabled(boolean isEnabled) { this.isEnabled = isEnabled; }

    /** @return the last synced at */
    public Instant getLastSyncedAt() { return lastSyncedAt; }

    /** @param lastSyncedAt the last synced at to set */
    public void setLastSyncedAt(Instant lastSyncedAt) { this.lastSyncedAt = lastSyncedAt; }

    /** @return the last sync status */
    public SyncStatus getLastSyncStatus() { return lastSyncStatus; }

    /** @param lastSyncStatus the last sync status to set */
    public void setLastSyncStatus(SyncStatus lastSyncStatus) { this.lastSyncStatus = lastSyncStatus; }

    /** @return the last sync error */
    public String getLastSyncError() { return lastSyncError; }

    /** @param lastSyncError the last sync error to set */
    public void setLastSyncError(String lastSyncError) { this.lastSyncError = lastSyncError; }

    /** @return the created at */
    public Instant getCreatedAt() { return createdAt; }

    /** @return the updated at */
    public Instant getUpdatedAt() { return updatedAt; }

    /** @return the AES-GCM encrypted feed URL */
    public String getFeedUrlEncrypted() { return feedUrlEncrypted; }

    /** @param feedUrlEncrypted the encrypted feed URL to set */
    public void setFeedUrlEncrypted(String feedUrlEncrypted) { this.feedUrlEncrypted = feedUrlEncrypted; }

    /** @return the masked feed URL for display */
    public String getFeedUrlHint() { return feedUrlHint; }

    /** @param feedUrlHint the masked feed URL to set */
    public void setFeedUrlHint(String feedUrlHint) { this.feedUrlHint = feedUrlHint; }

    /** @return the connectivity provider */
    public ConnectivityProvider getProvider() { return provider; }

    /** @param provider the connectivity provider to set */
    public void setProvider(ConnectivityProvider provider) { this.provider = provider; }
}
