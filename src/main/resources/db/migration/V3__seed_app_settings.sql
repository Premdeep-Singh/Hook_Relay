INSERT INTO app_settings (
    id,
    input_port,
    demo_target_port,
    default_max_attempts,
    default_initial_retry_delay_ms,
    default_max_retry_delay_ms,
    default_retention_seconds,
    updated_at
) VALUES (1, 8080, 8080, 5, 10000, 1800000, 86400, NOW())
ON CONFLICT (id) DO NOTHING;
