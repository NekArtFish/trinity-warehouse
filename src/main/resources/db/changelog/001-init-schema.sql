--liquibase formatted sql

--changeset cryotide:001-init-schema

-- 1. Линии отгрузки (1 линия, 2 линия РЕ)
CREATE TABLE lines (
                       id BIGSERIAL PRIMARY KEY,
                       code VARCHAR(32) NOT NULL UNIQUE,
                       name VARCHAR(100) NOT NULL
);

INSERT INTO lines (code, name) VALUES
                                   ('LINE_1', '1 линия'),
                                   ('LINE_2', '2 линия РЕ');

-- 2. Категории каталога внутри линии
CREATE TABLE categories (
                            id BIGSERIAL PRIMARY KEY,
                            line_id BIGINT NOT NULL REFERENCES lines(id),
                            name VARCHAR(255) NOT NULL,
                            sort_order INT NOT NULL DEFAULT 0,
                            CONSTRAINT uq_category_line_name UNIQUE (line_id, name)
);

-- 3. Товары (уникальны по связке линия + точное имя из Excel)
CREATE TABLE products (
                          id BIGSERIAL PRIMARY KEY,
                          line_id BIGINT NOT NULL REFERENCES lines(id),
                          category_id BIGINT NOT NULL REFERENCES categories(id),
                          raw_name VARCHAR(500) NOT NULL,
                          normalized_name VARCHAR(500) NOT NULL,
                          pack_size INT NOT NULL DEFAULT 1,
                          stock_qty INT NOT NULL DEFAULT 0,
                          is_active BOOLEAN NOT NULL DEFAULT TRUE,
                          updated_at TIMESTAMP NOT NULL DEFAULT NOW(),
                          CONSTRAINT uq_product_line_raw_name UNIQUE (line_id, raw_name)
);

CREATE INDEX idx_products_normalized_name ON products(normalized_name);

-- 4. Матрица цен (S, SR, XL)
CREATE TABLE product_prices (
                                id BIGSERIAL PRIMARY KEY,
                                product_id BIGINT NOT NULL REFERENCES products(id) ON DELETE CASCADE,
                                price_type VARCHAR(16) NOT NULL,
                                price NUMERIC(12, 2) NOT NULL,
                                CONSTRAINT uq_product_price_type UNIQUE (product_id, price_type)
);

-- 5. Пользователи (торговые, операторы, кладовщики)
CREATE TABLE users (
                       id BIGSERIAL PRIMARY KEY,
                       telegram_id BIGINT NOT NULL UNIQUE,
                       username VARCHAR(100),
                       full_name VARCHAR(255) NOT NULL,
                       manager_code VARCHAR(32),
                       role VARCHAR(32) NOT NULL DEFAULT 'MANAGER',
                       is_approved BOOLEAN NOT NULL DEFAULT FALSE,
                       created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

-- 6. Клиенты / точки доставки (сохранённые условия скидок и оплаты)
CREATE TABLE clients (
                         id BIGSERIAL PRIMARY KEY,
                         manager_id BIGINT NOT NULL REFERENCES users(id),
                         legal_name VARCHAR(255) NOT NULL,
                         address VARCHAR(500) NOT NULL,
                         default_line_id BIGINT REFERENCES lines(id),
                         default_price_type VARCHAR(16) NOT NULL DEFAULT 'S',
                         discount_percent NUMERIC(5, 2) NOT NULL DEFAULT 0,
                         payment_type VARCHAR(32) NOT NULL DEFAULT 'CASH',
                         created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

-- 7. Заказы (включая черновики DRAFT для защиты от обрыва сети)
CREATE TABLE orders (
                        id BIGSERIAL PRIMARY KEY,
                        manager_id BIGINT NOT NULL REFERENCES users(id),
                        client_id BIGINT NOT NULL REFERENCES clients(id),
                        line_id BIGINT NOT NULL REFERENCES lines(id),
                        price_type VARCHAR(16) NOT NULL,
                        discount_percent NUMERIC(5, 2) NOT NULL DEFAULT 0,
                        payment_type VARCHAR(32) NOT NULL,
                        status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
                        comment TEXT,
                        total_amount NUMERIC(14, 2) NOT NULL DEFAULT 0,
                        telegram_message_id BIGINT,
                        created_at TIMESTAMP NOT NULL DEFAULT NOW(),
                        updated_at TIMESTAMP NOT NULL DEFAULT NOW()
);

-- 8. Позиции внутри заказа (цена фиксируется на момент оформления)
CREATE TABLE order_items (
                             id BIGSERIAL PRIMARY KEY,
                             order_id BIGINT NOT NULL REFERENCES orders(id) ON DELETE CASCADE,
                             product_id BIGINT NOT NULL REFERENCES products(id),
                             quantity INT NOT NULL CHECK (quantity > 0),
                             price_at_order NUMERIC(12, 2) NOT NULL,
                             CONSTRAINT uq_order_product UNIQUE (order_id, product_id)
);

-- 9. Transactional Outbox для гарантированной отправки в топик Telegram
CREATE TABLE outbox_events (
                               id BIGSERIAL PRIMARY KEY,
                               event_type VARCHAR(64) NOT NULL,
                               payload JSONB NOT NULL,
                               status VARCHAR(32) NOT NULL DEFAULT 'NEW',
                               retry_count INT NOT NULL DEFAULT 0,
                               last_error TEXT,
                               created_at TIMESTAMP NOT NULL DEFAULT NOW(),
                               processed_at TIMESTAMP
);

CREATE INDEX idx_outbox_status ON outbox_events(status) WHERE status IN ('NEW', 'RETRY');
