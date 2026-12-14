CREATE INDEX idx_ai_usage_model_time
    ON ai_usage_events (workspace_id, model_id, occurred_at);
CREATE INDEX idx_ai_cost_workspace_kind_currency_time
    ON ai_cost_observations (workspace_id, cost_kind, currency, observed_at);
CREATE INDEX idx_ai_subscription_provider_time
    ON ai_subscription_fee_observations (workspace_id, provider_id, observed_at);
CREATE INDEX idx_ai_allowance_provider_time
    ON ai_allowance_observations (workspace_id, provider_id, observed_at);
