-- TechTide Stay: complete initial schema (PostgreSQL 16).
-- Money is BIGINT minor units, stay dates are DATE, instants are TIMESTAMPTZ.

CREATE TABLE users (
    id            UUID PRIMARY KEY,
    email         VARCHAR(255) UNIQUE NOT NULL CHECK (email = lower(email)),
    password_hash VARCHAR(255) NOT NULL,
    full_name     VARCHAR(255) NOT NULL,
    is_active     BOOLEAN      NOT NULL DEFAULT true,
    created_at    TIMESTAMPTZ  NOT NULL
);

CREATE TABLE hotels (
    id                              UUID PRIMARY KEY,
    name                            VARCHAR(255) NOT NULL,
    slug                            VARCHAR(120) UNIQUE NOT NULL,
    currency                        CHAR(3)      NOT NULL DEFAULT 'GBP',
    timezone                        VARCHAR(64)  NOT NULL DEFAULT 'Europe/London',
    country_code                    CHAR(2)      NOT NULL DEFAULT 'GB',
    address_line                    TEXT,
    city                            VARCHAR(120),
    postcode                        VARCHAR(32),
    contact_email                   VARCHAR(255) NOT NULL,
    contact_phone                   VARCHAR(64)  NOT NULL,
    widget_public_key               VARCHAR(64)  UNIQUE NOT NULL,
    allowed_origins                 JSONB        NOT NULL DEFAULT '[]',
    brand_config                    JSONB        NOT NULL DEFAULT '{}',
    payment_mode                    VARCHAR(32)  NOT NULL DEFAULT 'PAY_ON_ARRIVAL'
        CHECK (payment_mode IN ('STRIPE','PAYSTACK','STRIPE_OR_ARRIVAL','PAYSTACK_OR_ARRIVAL','PAY_ON_ARRIVAL')),
    stripe_publishable_key          VARCHAR(255),
    stripe_secret_encrypted         TEXT,
    stripe_webhook_secret_encrypted TEXT,
    paystack_public_key             VARCHAR(255),
    paystack_secret_encrypted       TEXT,
    deposit_percent                 INT          NOT NULL DEFAULT 100 CHECK (deposit_percent BETWEEN 0 AND 100),
    tax_percent                     NUMERIC(5,2) NOT NULL DEFAULT 0.00 CHECK (tax_percent >= 0),
    hold_ttl_minutes                INT          NOT NULL DEFAULT 15 CHECK (hold_ttl_minutes >= 1),
    ota_commission_baseline_percent NUMERIC(5,2) NOT NULL DEFAULT 15.00,
    check_in_time                   VARCHAR(16)  NOT NULL DEFAULT '15:00',
    check_out_time                  VARCHAR(16)  NOT NULL DEFAULT '11:00',
    is_active                       BOOLEAN      NOT NULL DEFAULT true,
    created_at                      TIMESTAMPTZ  NOT NULL,
    updated_at                      TIMESTAMPTZ  NOT NULL
);

CREATE TABLE hotel_members (
    id         UUID PRIMARY KEY,
    hotel_id   UUID        NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    user_id    UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    role       VARCHAR(32) NOT NULL CHECK (role IN ('OWNER','MANAGER','FRONT_DESK')),
    created_at TIMESTAMPTZ NOT NULL,
    UNIQUE (hotel_id, user_id)
);
CREATE INDEX idx_hotel_members_user ON hotel_members(user_id);

CREATE TABLE room_types (
    id                      UUID PRIMARY KEY,
    hotel_id                UUID         NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    name                    VARCHAR(255) NOT NULL,
    slug                    VARCHAR(120) NOT NULL,
    description             TEXT,
    max_adults              INT          NOT NULL DEFAULT 2,
    max_children            INT          NOT NULL DEFAULT 0,
    bed_config              VARCHAR(120),
    size_sqm                INT,
    base_nightly_rate_minor BIGINT       NOT NULL CHECK (base_nightly_rate_minor >= 0),
    total_units             INT          NOT NULL CHECK (total_units >= 1),
    amenities               JSONB        NOT NULL DEFAULT '[]',
    images                  JSONB        NOT NULL DEFAULT '[]',
    sort_order              INT          NOT NULL DEFAULT 0,
    is_active               BOOLEAN      NOT NULL DEFAULT true,
    created_at              TIMESTAMPTZ  NOT NULL,
    updated_at              TIMESTAMPTZ  NOT NULL,
    UNIQUE (hotel_id, slug)
);

CREATE TABLE room_units (
    id                UUID PRIMARY KEY,
    hotel_id          UUID        NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    room_type_id      UUID        NOT NULL REFERENCES room_types(id) ON DELETE CASCADE,
    unit_code         VARCHAR(64) NOT NULL,
    floor             VARCHAR(32),
    status            VARCHAR(32) NOT NULL DEFAULT 'AVAILABLE' CHECK (status IN ('AVAILABLE','MAINTENANCE','INACTIVE')),
    ical_export_token UUID        UNIQUE NOT NULL,
    created_at        TIMESTAMPTZ NOT NULL,
    UNIQUE (hotel_id, unit_code)
);
CREATE INDEX idx_room_units_type ON room_units(room_type_id);

CREATE TABLE rate_rules (
    id                  UUID PRIMARY KEY,
    hotel_id            UUID         NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    room_type_id        UUID         NOT NULL REFERENCES room_types(id) ON DELETE CASCADE,
    name                VARCHAR(120) NOT NULL,
    start_date          DATE         NOT NULL,
    end_date            DATE         NOT NULL,
    days_of_week        SMALLINT[]   NOT NULL DEFAULT '{1,2,3,4,5,6,7}',
    override_rate_minor BIGINT       CHECK (override_rate_minor >= 0),
    min_nights          INT          NOT NULL DEFAULT 1 CHECK (min_nights >= 1),
    is_closed           BOOLEAN      NOT NULL DEFAULT false,
    priority            INT          NOT NULL DEFAULT 0,
    created_at          TIMESTAMPTZ  NOT NULL,
    CHECK (end_date >= start_date)
);
CREATE INDEX idx_rate_rules_lookup ON rate_rules(room_type_id, start_date, end_date);

CREATE TABLE daily_inventory (
    id             UUID PRIMARY KEY,
    hotel_id       UUID        NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    room_type_id   UUID        NOT NULL REFERENCES room_types(id) ON DELETE CASCADE,
    stay_date      DATE        NOT NULL,
    total_sellable INT         NOT NULL CHECK (total_sellable >= 0),
    booked_count   INT         NOT NULL DEFAULT 0 CHECK (booked_count >= 0),
    held_count     INT         NOT NULL DEFAULT 0 CHECK (held_count >= 0),
    blocked_count  INT         NOT NULL DEFAULT 0 CHECK (blocked_count >= 0),
    updated_at     TIMESTAMPTZ NOT NULL,
    UNIQUE (room_type_id, stay_date),
    CONSTRAINT chk_no_overbooking CHECK (booked_count + held_count + blocked_count <= total_sellable)
);
CREATE INDEX idx_daily_inventory_hotel_date ON daily_inventory(hotel_id, stay_date);

CREATE SEQUENCE booking_reference_seq;

CREATE TABLE bookings (
    id                      UUID PRIMARY KEY,
    hotel_id                UUID         NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    room_type_id            UUID         NOT NULL REFERENCES room_types(id),
    room_unit_id            UUID         REFERENCES room_units(id),
    booking_reference       VARCHAR(32)  UNIQUE NOT NULL,
    -- SHA-256 of the secret given to the guest. References are sequential, so they cannot act as a password.
    guest_token_hash        VARCHAR(64),
    source                  VARCHAR(32)  NOT NULL
        CHECK (source IN ('DIRECT_WIDGET','DIRECT_LINK','BOOKING_COM','AIRBNB','EXPEDIA','WALK_IN','PHONE')),
    external_reservation_id VARCHAR(128),
    status                  VARCHAR(32)  NOT NULL
        CHECK (status IN ('PENDING_PAYMENT','CONFIRMED','CHECKED_IN','CHECKED_OUT','CANCELLED','EXPIRED','NO_SHOW','NEEDS_REFUND_OR_REASSIGN')),
    check_in_date           DATE         NOT NULL,
    check_out_date          DATE         NOT NULL,
    nights                  INT          NOT NULL CHECK (nights >= 1),
    rooms_count             INT          NOT NULL DEFAULT 1 CHECK (rooms_count >= 1),
    adults                  INT          NOT NULL DEFAULT 1,
    children                INT          NOT NULL DEFAULT 0,
    guest_name              VARCHAR(255) NOT NULL,
    guest_email             VARCHAR(255) NOT NULL,
    guest_phone             VARCHAR(64)  NOT NULL,
    guest_country           VARCHAR(64),
    special_requests        TEXT,
    currency                CHAR(3)      NOT NULL,
    subtotal_minor          BIGINT       NOT NULL,
    tax_minor               BIGINT       NOT NULL DEFAULT 0,
    total_minor             BIGINT       NOT NULL,
    deposit_due_minor       BIGINT       NOT NULL DEFAULT 0,
    amount_paid_minor       BIGINT       NOT NULL DEFAULT 0,
    payment_status          VARCHAR(32)  NOT NULL
        CHECK (payment_status IN ('UNPAID','DEPOSIT_PAID','PAID','COLLECT_AT_PROPERTY','REFUNDED')),
    hold_expires_at         TIMESTAMPTZ,
    confirmed_at            TIMESTAMPTZ,
    cancelled_at            TIMESTAMPTZ,
    cancellation_reason     TEXT,
    created_at              TIMESTAMPTZ  NOT NULL,
    updated_at              TIMESTAMPTZ  NOT NULL,
    CHECK (check_out_date > check_in_date)
);
CREATE INDEX idx_bookings_hotel_dates ON bookings(hotel_id, check_in_date, check_out_date);
CREATE INDEX idx_bookings_hotel_status ON bookings(hotel_id, status);
CREATE INDEX idx_bookings_status_hold ON bookings(status, hold_expires_at);
CREATE UNIQUE INDEX uq_bookings_external ON bookings(hotel_id, source, external_reservation_id)
    WHERE external_reservation_id IS NOT NULL;

CREATE TABLE booking_nights (
    id                 UUID PRIMARY KEY,
    booking_id         UUID   NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
    hotel_id           UUID   NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    room_type_id       UUID   NOT NULL REFERENCES room_types(id),
    stay_date          DATE   NOT NULL,
    rooms_count        INT    NOT NULL DEFAULT 1,
    nightly_rate_minor BIGINT NOT NULL
);
CREATE INDEX idx_booking_nights_hotel_date ON booking_nights(hotel_id, stay_date);
CREATE INDEX idx_booking_nights_booking ON booking_nights(booking_id);

CREATE TABLE payments (
    id                 UUID PRIMARY KEY,
    hotel_id           UUID         NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    booking_id         UUID         NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
    provider           VARCHAR(32)  NOT NULL CHECK (provider IN ('STRIPE','PAYSTACK','MANUAL')),
    provider_reference VARCHAR(255) NOT NULL,
    amount_minor       BIGINT       NOT NULL,
    currency           CHAR(3)      NOT NULL,
    status             VARCHAR(32)  NOT NULL CHECK (status IN ('PENDING','SUCCEEDED','FAILED','REFUNDED')),
    raw_payload        JSONB,
    created_at         TIMESTAMPTZ  NOT NULL,
    updated_at         TIMESTAMPTZ  NOT NULL,
    UNIQUE (provider, provider_reference)
);
CREATE INDEX idx_payments_booking ON payments(booking_id);

CREATE TABLE ota_connections (
    id                   UUID PRIMARY KEY,
    hotel_id             UUID        NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    room_type_id         UUID        NOT NULL REFERENCES room_types(id) ON DELETE CASCADE,
    room_unit_id         UUID        REFERENCES room_units(id) ON DELETE CASCADE,
    channel              VARCHAR(32) NOT NULL CHECK (channel IN ('BOOKING_COM','AIRBNB','EXPEDIA','CHANNEX','OTHER')),
    sync_mode            VARCHAR(32) NOT NULL CHECK (sync_mode IN ('ICAL','CHANNEL_API')),
    import_ical_url      TEXT,
    external_property_id VARCHAR(128),
    external_room_id     VARCHAR(128),
    is_enabled           BOOLEAN     NOT NULL DEFAULT true,
    last_synced_at       TIMESTAMPTZ,
    last_sync_status     VARCHAR(32) DEFAULT 'NEVER' CHECK (last_sync_status IN ('SUCCESS','ERROR','NEVER')),
    last_sync_error      TEXT,
    created_at           TIMESTAMPTZ NOT NULL,
    updated_at           TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_ota_connections_hotel ON ota_connections(hotel_id);
CREATE INDEX idx_ota_connections_external ON ota_connections(external_property_id, external_room_id);

CREATE TABLE external_calendar_blocks (
    id                UUID PRIMARY KEY,
    ota_connection_id UUID         NOT NULL REFERENCES ota_connections(id) ON DELETE CASCADE,
    hotel_id          UUID         NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    room_type_id      UUID         NOT NULL REFERENCES room_types(id) ON DELETE CASCADE,
    room_unit_id      UUID         REFERENCES room_units(id),
    external_uid      VARCHAR(512) NOT NULL,
    start_date        DATE         NOT NULL,
    end_date          DATE         NOT NULL,
    summary           VARCHAR(255),
    last_seen_at      TIMESTAMPTZ  NOT NULL,
    -- The nights on which this event actually incremented blocked_count. Only these are ever released.
    applied_dates     DATE[]       NOT NULL DEFAULT '{}',
    UNIQUE (ota_connection_id, external_uid)
);
CREATE INDEX idx_external_blocks_type ON external_calendar_blocks(room_type_id, start_date, end_date);

-- Manual maintenance / walk-in blocks. Kept as rows so they can be exported to iCal and safely undone.
CREATE TABLE inventory_blocks (
    id           UUID PRIMARY KEY,
    hotel_id     UUID         NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    room_type_id UUID         NOT NULL REFERENCES room_types(id) ON DELETE CASCADE,
    room_unit_id UUID         REFERENCES room_units(id) ON DELETE CASCADE,
    start_date   DATE         NOT NULL,
    end_date     DATE         NOT NULL,
    rooms_count  INT          NOT NULL CHECK (rooms_count >= 1),
    reason       VARCHAR(255),
    created_at   TIMESTAMPTZ  NOT NULL,
    CHECK (end_date > start_date)
);
CREATE INDEX idx_inventory_blocks_type ON inventory_blocks(room_type_id, start_date, end_date);

CREATE TABLE analytics_events (
    id           UUID PRIMARY KEY,
    hotel_id     UUID         NOT NULL REFERENCES hotels(id) ON DELETE CASCADE,
    event_type   VARCHAR(32)  NOT NULL CHECK (event_type IN ('WIDGET_LOAD','SEARCH','ROOM_SELECT','CHECKOUT_START','BOOKING_COMPLETE')),
    session_id   VARCHAR(128) NOT NULL,
    room_type_id UUID,
    metadata     JSONB        NOT NULL DEFAULT '{}',
    created_at   TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_analytics_events_lookup ON analytics_events(hotel_id, created_at, event_type);

CREATE TABLE email_logs (
    id         UUID PRIMARY KEY,
    hotel_id   UUID         REFERENCES hotels(id) ON DELETE CASCADE,
    recipient  VARCHAR(255) NOT NULL,
    subject    VARCHAR(500) NOT NULL,
    status     VARCHAR(32)  NOT NULL CHECK (status IN ('SENT','FAILED')),
    error      TEXT,
    created_at TIMESTAMPTZ  NOT NULL
);
CREATE INDEX idx_email_logs_hotel ON email_logs(hotel_id, created_at);

CREATE TABLE shedlock (
    name       VARCHAR(64)  NOT NULL PRIMARY KEY,
    lock_until TIMESTAMP    NOT NULL,
    locked_at  TIMESTAMP    NOT NULL,
    locked_by  VARCHAR(255) NOT NULL
);
