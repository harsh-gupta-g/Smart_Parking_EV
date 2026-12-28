CREATE DATABASE IF NOT EXISTS smart_parking_ev;

USE smart_parking_ev;

CREATE TABLE IF NOT EXISTS users (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    role          ENUM('ADMIN', 'OPERATOR') NOT NULL,
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_users_username UNIQUE (username)
);

CREATE TABLE IF NOT EXISTS floors (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    floor_number INT         NOT NULL,
    name         VARCHAR(60) NOT NULL,
    created_at   TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_floors_number UNIQUE (floor_number),
    CONSTRAINT chk_floors_number_positive CHECK (floor_number >= 1)
);

CREATE TABLE IF NOT EXISTS parking_spots (
    id         BIGINT AUTO_INCREMENT PRIMARY KEY,
    floor_id   BIGINT       NOT NULL,
    spot_code  VARCHAR(20)  NOT NULL,
    spot_type  ENUM('BIKE', 'COMPACT', 'LARGE', 'EV_CHARGING') NOT NULL,
    status     ENUM('AVAILABLE', 'OCCUPIED', 'MAINTENANCE')    NOT NULL DEFAULT 'AVAILABLE',
    charger_kw DECIMAL(5,2) NULL,
    created_at TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_spots_code UNIQUE (spot_code),
    CONSTRAINT fk_spots_floor FOREIGN KEY (floor_id) REFERENCES floors(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT chk_spots_charger_kw CHECK (
        (spot_type = 'EV_CHARGING' AND charger_kw IS NOT NULL AND charger_kw > 0)
        OR (spot_type <> 'EV_CHARGING' AND charger_kw IS NULL)
    ),
    INDEX idx_spots_floor_status (floor_id, status),
    INDEX idx_spots_type_status (spot_type, status)
);

CREATE TABLE IF NOT EXISTS tariff_configs (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    rate_type         ENUM('BIKE', 'COMPACT', 'LARGE', 'EV_BAY') NOT NULL,
    base_first_2hrs   DECIMAL(10,2) NOT NULL,
    extra_per_hour    DECIMAL(10,2) NOT NULL,
    weekend_flat_rate DECIMAL(10,2) NOT NULL,
    ev_per_kwh        DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    ev_grace_minutes  INT           NOT NULL DEFAULT 15,
    ev_idle_per_min   DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    updated_at        TIMESTAMP     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uk_tariff_rate_type UNIQUE (rate_type)
);

CREATE TABLE IF NOT EXISTS system_settings (
    setting_key   VARCHAR(60)  PRIMARY KEY,
    setting_value VARCHAR(100) NOT NULL,
    description   VARCHAR(255) NULL,
    updated_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS monthly_passes (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    license_plate VARCHAR(20)  NOT NULL,
    holder_name   VARCHAR(100) NOT NULL,
    valid_from    DATE         NOT NULL,
    valid_until   DATE         NOT NULL,
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_passes_plate_period UNIQUE (license_plate, valid_from, valid_until),
    CONSTRAINT chk_passes_dates CHECK (valid_until >= valid_from),
    INDEX idx_passes_plate_active_dates (license_plate, is_active, valid_from, valid_until)
);

CREATE TABLE IF NOT EXISTS vehicles (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    license_plate VARCHAR(20) NOT NULL,
    vehicle_type  ENUM('BIKE', 'CAR', 'EV_CAR', 'TRUCK') NOT NULL,
    created_at    TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_vehicles_plate UNIQUE (license_plate)
);

CREATE TABLE IF NOT EXISTS parking_tickets (
    id                 BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_code        VARCHAR(30)   NOT NULL,
    vehicle_id         BIGINT        NOT NULL,
    spot_id            BIGINT        NOT NULL,
    billed_rate_type   ENUM('BIKE', 'COMPACT', 'LARGE', 'EV_BAY') NOT NULL,
    surge_multiplier   DECIMAL(4,2)  NOT NULL DEFAULT 1.00,
    pass_applied       BOOLEAN       NOT NULL DEFAULT FALSE,
    entry_time         DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    exit_time          DATETIME      NULL,
    status             ENUM('ACTIVE', 'COMPLETED', 'CANCELLED') NOT NULL DEFAULT 'ACTIVE',
    created_by_user_id BIGINT        NOT NULL,
    active_vehicle_id  BIGINT GENERATED ALWAYS AS (IF(status = 'ACTIVE', vehicle_id, NULL)) STORED,
    active_spot_id     BIGINT GENERATED ALWAYS AS (IF(status = 'ACTIVE', spot_id, NULL)) STORED,
    CONSTRAINT uk_tickets_code UNIQUE (ticket_code),
    CONSTRAINT uk_tickets_active_vehicle UNIQUE (active_vehicle_id),
    CONSTRAINT uk_tickets_active_spot UNIQUE (active_spot_id),
    CONSTRAINT fk_tickets_vehicle FOREIGN KEY (vehicle_id) REFERENCES vehicles(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_tickets_spot FOREIGN KEY (spot_id) REFERENCES parking_spots(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    CONSTRAINT fk_tickets_user FOREIGN KEY (created_by_user_id) REFERENCES users(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_tickets_status_entry (status, entry_time)
);

CREATE TABLE IF NOT EXISTS ticket_spot_segments (
    id                BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_id         BIGINT        NOT NULL,
    spot_id           BIGINT        NOT NULL,
    rate_type         ENUM('BIKE', 'COMPACT', 'LARGE', 'EV_BAY') NOT NULL,
    base_first_2hrs   DECIMAL(10,2) NOT NULL,
    extra_per_hour    DECIMAL(10,2) NOT NULL,
    weekend_flat_rate DECIMAL(10,2) NOT NULL,
    start_time        DATETIME      NOT NULL,
    end_time          DATETIME      NULL,
    CONSTRAINT fk_segment_ticket FOREIGN KEY (ticket_id) REFERENCES parking_tickets(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_segment_spot FOREIGN KEY (spot_id) REFERENCES parking_spots(id)
        ON UPDATE RESTRICT ON DELETE RESTRICT,
    INDEX idx_segments_ticket_start (ticket_id, start_time)
);

CREATE TABLE IF NOT EXISTS ev_charging_sessions (
    id                  BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_id           BIGINT        NOT NULL,
    spot_id             BIGINT        NOT NULL,
    charger_kw          DECIMAL(5,2)  NOT NULL,
    rate_per_kwh        DECIMAL(10,2) NOT NULL,
    start_time          DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    end_time            DATETIME      NULL,
    kwh_consumed        DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    energy_fee          DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    idle_minutes_billed INT           NOT NULL DEFAULT 0,
    idle_fee            DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    status              ENUM('CHARGING', 'STOPPED') NOT NULL DEFAULT 'CHARGING',
    CONSTRAINT fk_charging_ticket FOREIGN KEY (ticket_id) REFERENCES parking_tickets(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_charging_spot FOREIGN KEY (spot_id) REFERENCES parking_spots(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_charging_ticket_status (ticket_id, status),
    INDEX idx_charging_start_time (start_time)
);

CREATE TABLE IF NOT EXISTS ev_waitlist (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_id   BIGINT NOT NULL,
    queued_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    promoted_at DATETIME NULL,
    status      ENUM('WAITING', 'PROMOTED', 'CANCELLED') NOT NULL DEFAULT 'WAITING',
    CONSTRAINT uk_waitlist_ticket UNIQUE (ticket_id),
    CONSTRAINT fk_waitlist_ticket FOREIGN KEY (ticket_id) REFERENCES parking_tickets(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_waitlist_status_queued (status, queued_at),
    INDEX idx_waitlist_status_promoted (status, promoted_at)
);

CREATE TABLE IF NOT EXISTS payments (
    id                   BIGINT AUTO_INCREMENT PRIMARY KEY,
    ticket_id            BIGINT        NOT NULL,
    parking_fee          DECIMAL(10,2) NOT NULL,
    charging_fee         DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    idle_fee             DECIMAL(10,2) NOT NULL DEFAULT 0.00,
    total_amount         DECIMAL(10,2) NOT NULL,
    payment_method       ENUM('CASH', 'CARD', 'UPI') NOT NULL,
    paid_at              DATETIME      NOT NULL DEFAULT CURRENT_TIMESTAMP,
    collected_by_user_id BIGINT        NOT NULL,
    CONSTRAINT uk_payments_ticket UNIQUE (ticket_id),
    CONSTRAINT fk_payments_ticket FOREIGN KEY (ticket_id) REFERENCES parking_tickets(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    CONSTRAINT fk_payments_user FOREIGN KEY (collected_by_user_id) REFERENCES users(id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    INDEX idx_payments_paid_at (paid_at)
);

CREATE TABLE IF NOT EXISTS audit_logs (
    id             BIGINT AUTO_INCREMENT PRIMARY KEY,
    actor_username VARCHAR(50)  NOT NULL,
    action_type    VARCHAR(40)  NOT NULL,
    entity_ref     VARCHAR(50)  NOT NULL,
    details        VARCHAR(255) NULL,
    created_at     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    INDEX idx_audit_created_at (created_at),
    INDEX idx_audit_action_type (action_type)
);
