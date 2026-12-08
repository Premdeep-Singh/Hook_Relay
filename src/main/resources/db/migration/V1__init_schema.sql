CREATE TABLE relays (
    id UUID PRIMARY KEY,
    name VARCHAR(255) NOT NULL UNIQUE,
    destination_url VARCHAR(2048) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    authentication_secret_hash VARCHAR(255) NOT NULL,
    signature_header VARCHAR(128),
    signature_secret VARCHAR(512),
    max_attempts INTEGER NOT NULL,
    initial_retry_delay BIGINT NOT NULL,
    max_retry_delay BIGINT NOT NULL,
    retention_duration BIGINT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);

CREATE TABLE webhook_events (
    id UUID PRIMARY KEY,
    relay_id UUID NOT NULL REFERENCES relays(id) ON DELETE CASCADE,
    destination_url VARCHAR(2048) NOT NULL,
    payload BYTEA NOT NULL,
    headers JSONB NOT NULL DEFAULT '{}'::jsonb,
    status VARCHAR(32) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL,
    initial_retry_delay BIGINT NOT NULL,
    max_retry_delay BIGINT NOT NULL,
    retention_duration BIGINT NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    last_attempt_at TIMESTAMPTZ,
    delivered_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    claimed_by VARCHAR(255),
    lease_expires_at TIMESTAMPTZ,
    failure_reason TEXT,
    replay_of_event_id UUID REFERENCES webhook_events(id) ON DELETE SET NULL
);

CREATE TABLE delivery_attempts (
    id UUID PRIMARY KEY,
    event_id UUID NOT NULL REFERENCES webhook_events(id) ON DELETE CASCADE,
    attempt_number INTEGER NOT NULL,
    attempted_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ NOT NULL,
    response_status_code INTEGER,
    response_duration_ms BIGINT NOT NULL,
    successful BOOLEAN NOT NULL,
    error_message TEXT
);

CREATE INDEX idx_webhook_events_poll
    ON webhook_events (status, next_attempt_at)
    WHERE status IN ('PENDING', 'RETRY_SCHEDULED');

CREATE INDEX idx_webhook_events_lease_recovery
    ON webhook_events (lease_expires_at)
    WHERE status = 'PROCESSING';

CREATE INDEX idx_webhook_events_relay_received
    ON webhook_events (relay_id, received_at DESC);

CREATE INDEX idx_webhook_events_status_received
    ON webhook_events (status, received_at DESC);

CREATE INDEX idx_delivery_attempts_event_attempt
    ON delivery_attempts (event_id, attempt_number ASC);
