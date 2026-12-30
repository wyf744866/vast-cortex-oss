-- 用量审计：网关请求级元数据与 Agent Run 终态。只落元数据，不落 Key 原文、prompt、回复或工具入参出参。
-- token 列可空且无 DEFAULT 0；占位字符串列不加 NOT NULL DEFAULT ''（Vastbase Oracle 模式兼容）。
-- vc_agent_run_audit.api_key_id 供跨 Key 覆盖防护。
-- HITL 多轮回写按 turn_id 幂等合并；本轮贡献列用于同轮二次写入时替换而非累加。

CREATE TABLE IF NOT EXISTS vast_cortex.vc_gateway_usage_log (
    id                  BIGSERIAL    NOT NULL,
    request_id          VARCHAR(64)  NOT NULL,
    api_key_id          VARCHAR(64),
    api_key_name        VARCHAR(128),
    endpoint            VARCHAR(32)  NOT NULL,
    requested_alias     VARCHAR(64),
    resolved_provider   VARCHAR(128),
    resolved_model      VARCHAR(128),
    stream              BOOLEAN      NOT NULL DEFAULT FALSE,
    status              VARCHAR(16)  NOT NULL,
    http_status         INTEGER,
    error_code          VARCHAR(64),
    prompt_tokens       INTEGER,
    completion_tokens   INTEGER,
    total_tokens        INTEGER,
    latency_ms          INTEGER,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_vc_gateway_usage_log PRIMARY KEY (id),
    CONSTRAINT uk_vc_gateway_usage_log_request_id UNIQUE (request_id)
);

CREATE INDEX IF NOT EXISTS idx_vc_gateway_usage_log_created_at
    ON vast_cortex.vc_gateway_usage_log (created_at);
CREATE INDEX IF NOT EXISTS idx_vc_gateway_usage_log_key_created
    ON vast_cortex.vc_gateway_usage_log (api_key_name, created_at);
CREATE INDEX IF NOT EXISTS idx_vc_gateway_usage_log_alias_created
    ON vast_cortex.vc_gateway_usage_log (requested_alias, created_at);
CREATE INDEX IF NOT EXISTS idx_vc_gateway_usage_log_endpoint_created
    ON vast_cortex.vc_gateway_usage_log (endpoint, created_at);
CREATE INDEX IF NOT EXISTS idx_vc_gateway_usage_log_status_created
    ON vast_cortex.vc_gateway_usage_log (status, created_at);

CREATE TABLE IF NOT EXISTS vast_cortex.vc_agent_run_audit (
    id                  BIGSERIAL    NOT NULL,
    run_id              VARCHAR(128) NOT NULL,
    session_id          VARCHAR(128),
    source              VARCHAR(16)  NOT NULL,
    agent_id            VARCHAR(64),
    agent_name          VARCHAR(128),
    user_id             VARCHAR(64),
    end_user_id         VARCHAR(128),
    api_key_id          VARCHAR(64),
    api_key_name        VARCHAR(128),
    sandbox_mode        VARCHAR(16),
    status              VARCHAR(16)  NOT NULL,
    error_code          VARCHAR(64),
    tool_call_count     INTEGER      NOT NULL DEFAULT 0,
    tool_summary        JSONB,
    prompt_tokens       INTEGER,
    completion_tokens   INTEGER,
    total_tokens        INTEGER,
    latency_ms          INTEGER,
    started_at          TIMESTAMP,
    finished_at         TIMESTAMP,
    turn_id                  VARCHAR(64),
    turn_started_at          TIMESTAMP,
    turn_tool_call_count     INTEGER,
    turn_tool_summary        JSONB,
    turn_prompt_tokens       INTEGER,
    turn_completion_tokens   INTEGER,
    turn_total_tokens        INTEGER,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT pk_vc_agent_run_audit PRIMARY KEY (id),
    CONSTRAINT uk_vc_agent_run_audit_run_id UNIQUE (run_id)
);

CREATE INDEX IF NOT EXISTS idx_vc_agent_run_audit_started_at
    ON vast_cortex.vc_agent_run_audit (started_at);
CREATE INDEX IF NOT EXISTS idx_vc_agent_run_audit_user_started
    ON vast_cortex.vc_agent_run_audit (user_id, started_at);
CREATE INDEX IF NOT EXISTS idx_vc_agent_run_audit_source_started
    ON vast_cortex.vc_agent_run_audit (source, started_at);
CREATE INDEX IF NOT EXISTS idx_vc_agent_run_audit_agent_started
    ON vast_cortex.vc_agent_run_audit (agent_id, started_at);
CREATE INDEX IF NOT EXISTS idx_vc_agent_run_audit_status_started
    ON vast_cortex.vc_agent_run_audit (status, started_at);
CREATE INDEX IF NOT EXISTS idx_vc_agent_run_audit_key_started
    ON vast_cortex.vc_agent_run_audit (api_key_name, started_at);
CREATE INDEX IF NOT EXISTS idx_vc_agent_run_audit_key_id_started
    ON vast_cortex.vc_agent_run_audit (api_key_id, started_at);
