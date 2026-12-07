CREATE TABLE ai_usage_events (
    id UUID PRIMARY KEY,
    workspace_id VARCHAR(100) NOT NULL,
    provider_id VARCHAR(64) NOT NULL,
    source_id VARCHAR(80) NOT NULL,
    source_event_id VARCHAR(160) NOT NULL,
    model_id VARCHAR(160),
    occurred_at TIMESTAMP WITH TIME ZONE NOT NULL,
    received_at TIMESTAMP WITH TIME ZONE NOT NULL,
    input_tokens BIGINT,
    output_tokens BIGINT,
    cached_input_tokens BIGINT,
    cache_creation_tokens BIGINT,
    reasoning_tokens BIGINT,
    duration_ms BIGINT,
    outcome VARCHAR(32) NOT NULL,
    CONSTRAINT uk_ai_usage_event_idempotency UNIQUE (workspace_id, source_id, source_event_id),
    CONSTRAINT ck_ai_usage_tokens_nonnegative CHECK (
        (input_tokens IS NULL OR input_tokens >= 0) AND
        (output_tokens IS NULL OR output_tokens >= 0) AND
        (cached_input_tokens IS NULL OR cached_input_tokens >= 0) AND
        (cache_creation_tokens IS NULL OR cache_creation_tokens >= 0) AND
        (reasoning_tokens IS NULL OR reasoning_tokens >= 0) AND
        (duration_ms IS NULL OR duration_ms >= 0)
    )
);
CREATE INDEX idx_ai_usage_workspace_time ON ai_usage_events (workspace_id, occurred_at);
CREATE INDEX idx_ai_usage_provider_time ON ai_usage_events (workspace_id, provider_id, occurred_at);

CREATE TABLE ai_pricing_snapshots (
    id UUID PRIMARY KEY,
    workspace_id VARCHAR(100) NOT NULL,
    provider_id VARCHAR(64) NOT NULL,
    source_id VARCHAR(80) NOT NULL,
    source_snapshot_id UUID NOT NULL,
    model_id VARCHAR(160) NOT NULL,
    token_category VARCHAR(64) NOT NULL,
    unit_price DECIMAL(24, 10) NOT NULL,
    pricing_unit VARCHAR(32) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    effective_from TIMESTAMP WITH TIME ZONE NOT NULL,
    effective_to TIMESTAMP WITH TIME ZONE,
    source_reference VARCHAR(200) NOT NULL,
    observed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_ai_pricing_snapshot UNIQUE (workspace_id, provider_id, source_snapshot_id),
    CONSTRAINT uk_ai_pricing_source_snapshot UNIQUE (workspace_id, source_id, source_snapshot_id),
    CONSTRAINT ck_ai_pricing_nonnegative CHECK (unit_price >= 0),
    CONSTRAINT ck_ai_pricing_effective_period CHECK (effective_to IS NULL OR effective_to > effective_from)
);
CREATE INDEX idx_ai_pricing_provider_model ON ai_pricing_snapshots (workspace_id, provider_id, model_id, effective_from);

CREATE TABLE ai_cost_observations (
    id UUID PRIMARY KEY,
    workspace_id VARCHAR(100) NOT NULL,
    provider_id VARCHAR(64) NOT NULL,
    source_id VARCHAR(80) NOT NULL,
    source_observation_id VARCHAR(160) NOT NULL,
    usage_event_id UUID,
    cost_kind VARCHAR(32) NOT NULL,
    amount DECIMAL(24, 10) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    pricing_snapshot_id UUID,
    observed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_ai_cost_usage_event FOREIGN KEY (usage_event_id) REFERENCES ai_usage_events (id),
    CONSTRAINT fk_ai_cost_pricing_snapshot FOREIGN KEY (pricing_snapshot_id) REFERENCES ai_pricing_snapshots (id),
    CONSTRAINT uk_ai_cost_observation_idempotency UNIQUE (workspace_id, source_id, source_observation_id),
    CONSTRAINT ck_ai_cost_nonnegative CHECK (amount >= 0)
);
CREATE INDEX idx_ai_cost_workspace_time ON ai_cost_observations (workspace_id, observed_at);

CREATE TABLE ai_allowance_observations (
    id UUID PRIMARY KEY,
    workspace_id VARCHAR(100) NOT NULL,
    provider_id VARCHAR(64) NOT NULL,
    source_id VARCHAR(80) NOT NULL,
    source_observation_id VARCHAR(160) NOT NULL,
    window_kind VARCHAR(64) NOT NULL,
    unit VARCHAR(32) NOT NULL,
    limit_value DECIMAL(24, 6),
    used_value DECIMAL(24, 6),
    window_started_at TIMESTAMP WITH TIME ZONE,
    resets_at TIMESTAMP WITH TIME ZONE,
    observed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    provenance VARCHAR(32) NOT NULL,
    CONSTRAINT uk_ai_allowance_observation_idempotency UNIQUE (workspace_id, source_id, source_observation_id),
    CONSTRAINT ck_ai_allowance_nonnegative CHECK (
        (limit_value IS NULL OR limit_value >= 0) AND (used_value IS NULL OR used_value >= 0)
    )
);
CREATE INDEX idx_ai_allowance_workspace_time ON ai_allowance_observations (workspace_id, observed_at);

CREATE TABLE ai_subscription_fee_observations (
    id UUID PRIMARY KEY,
    workspace_id VARCHAR(100) NOT NULL,
    provider_id VARCHAR(64) NOT NULL,
    source_id VARCHAR(80) NOT NULL,
    source_observation_id VARCHAR(160) NOT NULL,
    plan_id VARCHAR(120) NOT NULL,
    plan_name VARCHAR(160) NOT NULL,
    billing_period VARCHAR(32) NOT NULL,
    amount DECIMAL(24, 10) NOT NULL,
    currency VARCHAR(3) NOT NULL,
    period_started_at TIMESTAMP WITH TIME ZONE,
    period_ends_at TIMESTAMP WITH TIME ZONE,
    observed_at TIMESTAMP WITH TIME ZONE NOT NULL,
    provenance VARCHAR(32) NOT NULL,
    CONSTRAINT uk_ai_subscription_fee_idempotency UNIQUE (workspace_id, source_id, source_observation_id),
    CONSTRAINT ck_ai_subscription_fee_nonnegative CHECK (amount >= 0)
);
CREATE INDEX idx_ai_subscription_fee_workspace_time ON ai_subscription_fee_observations (workspace_id, observed_at);

CREATE TABLE ai_source_status (
    id UUID PRIMARY KEY,
    workspace_id VARCHAR(100) NOT NULL,
    provider_id VARCHAR(64) NOT NULL,
    source_id VARCHAR(80) NOT NULL,
    connection_status VARCHAR(32) NOT NULL,
    last_successful_batch_at TIMESTAMP WITH TIME ZONE NOT NULL,
    last_event_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT uk_ai_source_status UNIQUE (workspace_id, provider_id, source_id)
);
