-- Batch A: channel provider identity and encrypted iCal feed URLs. Additive only: nothing is dropped or renamed.

-- 1. Which connectivity provider runs a connection (separate from which OTA it is). Existing rows are backfilled.
ALTER TABLE ota_connections ADD COLUMN provider VARCHAR(32) NOT NULL DEFAULT 'ICAL';
UPDATE ota_connections SET provider = 'CHANNEX' WHERE sync_mode = 'CHANNEL_API';
ALTER TABLE ota_connections ADD CONSTRAINT ota_connections_provider_check CHECK (provider IN ('ICAL', 'CHANNEX'));

-- 2. Feed URLs are secrets (they usually contain a private token). The application encrypts them with AES-GCM and
--    keeps a short masked hint for display. The legacy plaintext column stays, nullable, and is emptied at startup.
ALTER TABLE ota_connections ADD COLUMN feed_url_encrypted TEXT;
ALTER TABLE ota_connections ADD COLUMN feed_url_hint VARCHAR(255);

-- 3. More OTA identities. The constraint created inline in V1 gets Postgres' default name.
ALTER TABLE ota_connections DROP CONSTRAINT IF EXISTS ota_connections_channel_check;
ALTER TABLE ota_connections ADD CONSTRAINT ota_connections_channel_check
    CHECK (channel IN ('BOOKING_COM', 'AIRBNB', 'EXPEDIA', 'AGODA', 'HOTELS_COM', 'CHANNEX', 'OTHER'));
