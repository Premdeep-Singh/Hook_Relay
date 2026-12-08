CREATE TABLE app_settings (
    id INTEGER PRIMARY KEY,
    input_port INTEGER NOT NULL,
    demo_target_port INTEGER NOT NULL,
    default_max_attempts INTEGER NOT NULL,
    default_initial_retry_delay_ms BIGINT NOT NULL,
    default_max_retry_delay_ms BIGINT NOT NULL,
    default_retention_seconds BIGINT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL
);
