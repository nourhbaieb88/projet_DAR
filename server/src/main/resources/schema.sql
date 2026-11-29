-- Schema EventMaster (H2). Contraintes d'integrite = derniere ligne de defense contre la sur-reservation.
CREATE TABLE IF NOT EXISTS users (
    id            BIGINT AUTO_INCREMENT PRIMARY KEY,
    name          VARCHAR(100) NOT NULL,
    email         VARCHAR(150) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    role          VARCHAR(10)  NOT NULL,
    created_at    TIMESTAMP    NOT NULL,
    CONSTRAINT ck_user_role CHECK (role IN ('USER', 'ADMIN'))
);

CREATE TABLE IF NOT EXISTS events (
    id          BIGINT AUTO_INCREMENT PRIMARY KEY,
    title       VARCHAR(120)  NOT NULL,
    description VARCHAR(2000) NOT NULL DEFAULT '',
    category    VARCHAR(50)   NOT NULL,
    location    VARCHAR(120)  NOT NULL,
    starts_at   TIMESTAMP     NOT NULL,
    capacity    INT           NOT NULL,
    reserved    INT           NOT NULL DEFAULT 0,
    status      VARCHAR(12)   NOT NULL,
    CONSTRAINT ck_event_capacity CHECK (capacity > 0),
    CONSTRAINT ck_event_reserved CHECK (reserved >= 0 AND reserved <= capacity),
    CONSTRAINT ck_event_status CHECK (status IN ('DRAFT', 'PUBLISHED', 'CANCELLED'))
);
CREATE INDEX IF NOT EXISTS idx_events_category ON events (category);
CREATE INDEX IF NOT EXISTS idx_events_starts_at ON events (starts_at);

-- "active" vaut 1 tant que la reservation est confirmee, NULL sinon :
-- la contrainte UNIQUE (user, event, active) interdit deux reservations actives du meme utilisateur.
CREATE TABLE IF NOT EXISTS reservations (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    reference    VARCHAR(20) NOT NULL UNIQUE,
    user_id      BIGINT      NOT NULL,
    event_id     BIGINT      NOT NULL,
    quantity     INT         NOT NULL DEFAULT 1,
    status       VARCHAR(12) NOT NULL,
    active       TINYINT,
    reminded     BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP   NOT NULL,
    cancelled_at TIMESTAMP,
    CONSTRAINT fk_res_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_res_event FOREIGN KEY (event_id) REFERENCES events (id),
    CONSTRAINT ck_res_status CHECK (status IN ('CONFIRMED', 'CANCELLED')),
    CONSTRAINT uq_res_active UNIQUE (user_id, event_id, active)
);
CREATE INDEX IF NOT EXISTS idx_res_event ON reservations (event_id);
CREATE INDEX IF NOT EXISTS idx_res_user ON reservations (user_id);

CREATE TABLE IF NOT EXISTS waitlist_entries (
    id               BIGINT AUTO_INCREMENT PRIMARY KEY,
    user_id          BIGINT      NOT NULL,
    event_id         BIGINT      NOT NULL,
    status           VARCHAR(12) NOT NULL,
    active           TINYINT,
    created_at       TIMESTAMP   NOT NULL,
    offer_expires_at TIMESTAMP,
    CONSTRAINT fk_wl_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT fk_wl_event FOREIGN KEY (event_id) REFERENCES events (id),
    CONSTRAINT ck_wl_status CHECK (status IN ('WAITING', 'OFFERED', 'ACCEPTED', 'DECLINED', 'EXPIRED', 'LEFT')),
    CONSTRAINT uq_wl_active UNIQUE (user_id, event_id, active)
);
CREATE INDEX IF NOT EXISTS idx_wl_event_status ON waitlist_entries (event_id, status);

-- Table de notifications = historique + "outbox" : published_at est NULL tant que le message JMS
-- n'a pas ete publie (broker indisponible) ; un job de reprise republie ensuite.
CREATE TABLE IF NOT EXISTS notifications (
    id           BIGINT AUTO_INCREMENT PRIMARY KEY,
    msg_id       VARCHAR(40)  NOT NULL UNIQUE,
    user_id      BIGINT       NOT NULL,
    event_id     BIGINT,
    type         VARCHAR(30)  NOT NULL,
    title        VARCHAR(150) NOT NULL,
    message      VARCHAR(600) NOT NULL,
    created_at   TIMESTAMP    NOT NULL,
    read_at      TIMESTAMP,
    published_at TIMESTAMP,
    CONSTRAINT fk_notif_user FOREIGN KEY (user_id) REFERENCES users (id)
);
CREATE INDEX IF NOT EXISTS idx_notif_user ON notifications (user_id, created_at);
