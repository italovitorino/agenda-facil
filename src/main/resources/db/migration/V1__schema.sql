-- Catálogo de serviços oferecidos (RF01). Somente serviços cadastrados podem ser agendados (RN02).
CREATE TABLE services (
    id               BIGSERIAL      PRIMARY KEY,
    name             VARCHAR(100)   NOT NULL UNIQUE,
    description      VARCHAR(255)   NOT NULL,
    price            NUMERIC(10, 2) NOT NULL CHECK (price >= 0),
    duration_minutes INTEGER        NOT NULL CHECK (duration_minutes > 0)
);

-- Agendamentos. O intervalo ocupado é semiaberto: [start_at, end_at).
-- end_at é gravado no momento do agendamento (start_at + duração do serviço),
-- de modo que alterações futuras na duração de um serviço não afetem reservas existentes.
CREATE TABLE appointments (
    id             BIGSERIAL    PRIMARY KEY,
    service_id     BIGINT       NOT NULL REFERENCES services (id),
    client_name    VARCHAR(100) NOT NULL,
    client_contact VARCHAR(100) NOT NULL,
    start_at       TIMESTAMP    NOT NULL,
    end_at         TIMESTAMP    NOT NULL,
    status         VARCHAR(20)  NOT NULL CHECK (status IN ('CONFIRMED', 'CANCELLED')),
    created_at     TIMESTAMP    NOT NULL,
    cancelled_at   TIMESTAMP,
    CONSTRAINT appointments_valid_interval CHECK (end_at > start_at),
    -- RN04 garantida pelo próprio banco, inclusive sob concorrência:
    -- dois agendamentos CONFIRMED não podem ter intervalos sobrepostos.
    -- Agendamentos cancelados ficam fora da restrição (RN06).
    CONSTRAINT appointments_no_overlap
        EXCLUDE USING gist (tsrange(start_at, end_at) WITH &&) WHERE (status = 'CONFIRMED')
);

CREATE INDEX idx_appointments_start_at ON appointments (start_at);
