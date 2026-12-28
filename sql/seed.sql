USE smart_parking_ev;

INSERT INTO users (username, password_hash, full_name, role, is_active)
VALUES
    ('admin', '65536:16h/sortnkhUpN1aCpAVJQ==:aRaj+EDOHpDROvRuve3sp1F/OrCiaM/lgnkMwkA1Gus=', 'Facility Administrator', 'ADMIN', TRUE),
    ('operator1', '65536:JwHVYES2h7AvuFUIhURx+w==:OEqZRuEWPM6JVK+uRADG9oKO85nUeiw81XRvy2eBGHc=', 'Gate Operator 1', 'OPERATOR', TRUE)
ON DUPLICATE KEY UPDATE full_name = VALUES(full_name);

INSERT INTO floors (floor_number, name)
VALUES
    (1, 'Ground Floor'),
    (2, 'Upper Floor')
ON DUPLICATE KEY UPDATE name = VALUES(name);

INSERT INTO parking_spots (floor_id, spot_code, spot_type, status, charger_kw)
SELECT f.id, s.spot_code, s.spot_type, s.status, s.charger_kw
FROM floors f
JOIN (
    SELECT 1 AS floor_number, 'F1-B01'  AS spot_code, 'BIKE'        AS spot_type, 'AVAILABLE'   AS status, NULL  AS charger_kw
    UNION ALL SELECT 1, 'F1-B02',  'BIKE',        'AVAILABLE',   NULL
    UNION ALL SELECT 1, 'F1-C01',  'COMPACT',     'AVAILABLE',   NULL
    UNION ALL SELECT 1, 'F1-C02',  'COMPACT',     'AVAILABLE',   NULL
    UNION ALL SELECT 1, 'F1-C03',  'COMPACT',     'AVAILABLE',   NULL
    UNION ALL SELECT 1, 'F1-EV01', 'EV_CHARGING', 'AVAILABLE',   7.00
    UNION ALL SELECT 1, 'F1-EV02', 'EV_CHARGING', 'AVAILABLE',  50.00
    UNION ALL SELECT 2, 'F2-C01',  'COMPACT',     'AVAILABLE',   NULL
    UNION ALL SELECT 2, 'F2-C02',  'COMPACT',     'MAINTENANCE', NULL
    UNION ALL SELECT 2, 'F2-L01',  'LARGE',       'AVAILABLE',   NULL
    UNION ALL SELECT 2, 'F2-L02',  'LARGE',       'AVAILABLE',   NULL
    UNION ALL SELECT 2, 'F2-EV01', 'EV_CHARGING', 'AVAILABLE',  50.00
) s ON f.floor_number = s.floor_number
ON DUPLICATE KEY UPDATE spot_type = VALUES(spot_type);

INSERT INTO tariff_configs (rate_type, base_first_2hrs, extra_per_hour, weekend_flat_rate, ev_per_kwh, ev_grace_minutes, ev_idle_per_min)
VALUES
    ('BIKE',    20.00, 10.00,  50.00,  0.00, 15, 0.00),
    ('COMPACT', 40.00, 20.00, 120.00,  0.00, 15, 0.00),
    ('LARGE',   80.00, 40.00, 220.00,  0.00, 15, 0.00),
    ('EV_BAY',  50.00, 25.00, 140.00, 15.00, 15, 5.00)
ON DUPLICATE KEY UPDATE
    base_first_2hrs = VALUES(base_first_2hrs),
    extra_per_hour = VALUES(extra_per_hour),
    weekend_flat_rate = VALUES(weekend_flat_rate),
    ev_per_kwh = VALUES(ev_per_kwh),
    ev_grace_minutes = VALUES(ev_grace_minutes),
    ev_idle_per_min = VALUES(ev_idle_per_min);

INSERT INTO system_settings (setting_key, setting_value, description)
VALUES
    ('surge_occupancy_threshold_pct', '80',   'Occupancy percentage above which surge pricing activates'),
    ('surge_multiplier',              '1.25', 'Multiplier applied to parking fee during peak surge'),
    ('weekend_flat_enabled',          'true', 'Use weekend flat rate on Saturday and Sunday')
ON DUPLICATE KEY UPDATE setting_value = VALUES(setting_value);

INSERT INTO monthly_passes (license_plate, holder_name, valid_from, valid_until, is_active)
VALUES
    ('MH12PASS01', 'Sample Pass Holder', '2026-01-01', '2027-12-31', TRUE)
ON DUPLICATE KEY UPDATE holder_name = VALUES(holder_name);
