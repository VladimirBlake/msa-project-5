-- ═══════════════════════════════════════════════════════════════════
-- Инициализация БД logistics: создание таблиц и тестовых данных
-- ═══════════════════════════════════════════════════════════════════

-- 1. Водители
CREATE TABLE IF NOT EXISTS drivers (
    driver_id   SERIAL PRIMARY KEY,
    full_name   VARCHAR(200) NOT NULL,
    phone       VARCHAR(20),
    license_no  VARCHAR(50),
    created_at  TIMESTAMP DEFAULT NOW()
);

-- 2. Транспорт
CREATE TABLE IF NOT EXISTS vehicles (
    vehicle_id    SERIAL PRIMARY KEY,
    plate_number  VARCHAR(20) NOT NULL,
    model         VARCHAR(100),
    capacity_kg   NUMERIC(10,2),
    created_at    TIMESTAMP DEFAULT NOW()
);

-- 3. Заказчики
CREATE TABLE IF NOT EXISTS clients (
    client_id    SERIAL PRIMARY KEY,
    company_name VARCHAR(200) NOT NULL,
    contact_name VARCHAR(200),
    phone        VARCHAR(20),
    email        VARCHAR(200),
    created_at   TIMESTAMP DEFAULT NOW()
);

-- 4. Перевозки
CREATE TABLE IF NOT EXISTS shipments (
    shipment_id   SERIAL PRIMARY KEY,
    client_id     INT REFERENCES clients(client_id),
    driver_id     INT REFERENCES drivers(driver_id),
    vehicle_id    INT REFERENCES vehicles(vehicle_id),
    origin        VARCHAR(300),
    destination   VARCHAR(300),
    weight_kg     NUMERIC(10,2),
    status        VARCHAR(30) DEFAULT 'created',
    created_at    TIMESTAMP DEFAULT NOW(),
    delivered_at  TIMESTAMP
);

-- 5. События по перевозкам
CREATE TABLE IF NOT EXISTS shipment_events (
    event_id     SERIAL PRIMARY KEY,
    shipment_id  INT REFERENCES shipments(shipment_id),
    event_type   VARCHAR(50) NOT NULL,
    description  TEXT,
    event_time   TIMESTAMP DEFAULT NOW()
);

-- ═══════════════════════════════════════════════════════════════════
-- Тестовые данные (небольшой объём для демонстрации)
-- ═══════════════════════════════════════════════════════════════════

INSERT INTO drivers (full_name, phone, license_no) VALUES
    ('Иванов Иван Иванович',   '+7-900-111-0001', 'DL-00001'),
    ('Петров Пётр Петрович',   '+7-900-111-0002', 'DL-00002'),
    ('Сидоров Сидор Сидорович', '+7-900-111-0003', 'DL-00003');

INSERT INTO vehicles (plate_number, model, capacity_kg) VALUES
    ('А001АА77', 'КАМАЗ 65115',   15000.00),
    ('В002ВВ77', 'ГАЗель NEXT',   1500.00),
    ('С003СС77', 'MAN TGX 18.500', 25000.00);

INSERT INTO clients (company_name, contact_name, phone, email) VALUES
    ('ООО Логистик-Трейд',  'Смирнов А.А.', '+7-495-100-0001', 'trade@example.com'),
    ('ЗАО ТрансКарго',      'Козлов Б.Б.',  '+7-495-100-0002', 'cargo@example.com'),
    ('ИП Грузовой Экспресс', 'Морозова В.В.', '+7-495-100-0003', 'express@example.com');

INSERT INTO shipments (client_id, driver_id, vehicle_id, origin, destination, weight_kg, status, created_at) VALUES
    (1, 1, 1, 'Москва',            'Санкт-Петербург', 12000.00, 'delivered', NOW() - INTERVAL '2 days'),
    (2, 2, 2, 'Нижний Новгород',   'Казань',          800.00,   'in_transit', NOW() - INTERVAL '1 day'),
    (3, 3, 3, 'Екатеринбург',      'Новосибирск',     22000.00, 'created',   NOW()),
    (1, 2, 1, 'Москва',            'Ростов-на-Дону',  14000.00, 'delivered', NOW() - INTERVAL '5 days'),
    (2, 1, 3, 'Самара',            'Уфа',             18000.00, 'in_transit', NOW() - INTERVAL '3 hours');

INSERT INTO shipment_events (shipment_id, event_type, description, event_time) VALUES
    (1, 'created',    'Перевозка создана',           NOW() - INTERVAL '2 days'),
    (1, 'picked_up',  'Груз забран со склада',       NOW() - INTERVAL '2 days' + INTERVAL '2 hours'),
    (1, 'in_transit', 'Груз в пути',                 NOW() - INTERVAL '1 day'),
    (1, 'delivered',  'Груз доставлен получателю',   NOW() - INTERVAL '12 hours'),
    (2, 'created',    'Перевозка создана',           NOW() - INTERVAL '1 day'),
    (2, 'picked_up',  'Груз забран',                 NOW() - INTERVAL '1 day' + INTERVAL '1 hour'),
    (2, 'in_transit', 'Груз в пути',                 NOW() - INTERVAL '6 hours'),
    (3, 'created',    'Перевозка создана',           NOW()),
    (4, 'created',    'Перевозка создана',           NOW() - INTERVAL '5 days'),
    (4, 'delivered',  'Доставлено',                  NOW() - INTERVAL '3 days'),
    (5, 'created',    'Перевозка создана',           NOW() - INTERVAL '3 hours'),
    (5, 'in_transit', 'Груз в пути',                 NOW() - INTERVAL '1 hour');
