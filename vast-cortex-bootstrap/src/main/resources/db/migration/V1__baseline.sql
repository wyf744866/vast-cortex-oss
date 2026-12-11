-- OSS edition single baseline（终态建表，已把商业仓增量 ALTER/回填折进 CREATE）。
-- 不含 convert/verify/eval 专属对象。
--
-- 不含向量扩展（vector / hstore / uuid-ossp）：由所选向量后端在索引构建时各自负责
-- （pgvector → PgVectorStore.initializeSchema；vastbase → 内核内置、不建扩展）。
-- 不含 vast_cortex.rag_vector_store_*（由向量后端按 embedding 维度运行时创建）。
--
-- 占位字符串列不加 NOT NULL / DEFAULT ''：Vastbase Oracle 模式下 '' ≡ NULL，
-- 否则默认值与显式写入空串都会违反 NOT NULL。应用读库侧按 null→"" 处理。

CREATE SCHEMA IF NOT EXISTS vast_cortex;

-- 供应商：一个上游连接挂多个模型。api_key 为 AES-256 密文。
-- template_id：内置模板标识，自定义行保持 NULL；方言由模板清单派生。
-- headers：静态出站 HTTP 头（string→string JSON）；NULL/空对象表示不附加。
CREATE TABLE IF NOT EXISTS vast_cortex.vc_llm_provider (
    id           VARCHAR(64)  NOT NULL,
    name         VARCHAR(128) NOT NULL,
    base_url     TEXT         NOT NULL,
    api_key      TEXT,
    template_id  VARCHAR(64),
    headers      JSONB,
    created_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_vc_llm_provider_template_id
    ON vast_cortex.vc_llm_provider (template_id);

-- 模型目录。类型专属字段在 config JSONB。选用哪一条由 vc_system_model 指定。
-- probe_*：探活结果，不复用 updated_at，避免与配置改动时间混淆。
CREATE TABLE IF NOT EXISTS vast_cortex.llm_model_config (
    id              VARCHAR(64)       NOT NULL,
    name            VARCHAR(128),
    model_type      VARCHAR(16)       NOT NULL,
    config          JSONB             NOT NULL DEFAULT '{}'::jsonb,
    api_key         TEXT,
    provider_id     VARCHAR(64),
    vision          BOOLEAN           NOT NULL DEFAULT FALSE,
    enabled         BOOLEAN           NOT NULL DEFAULT TRUE,
    probe_status    VARCHAR(32)       NOT NULL DEFAULT 'UNPROBED',
    probe_summary   TEXT,
    probe_message   VARCHAR(512),
    probe_failures  INTEGER           NOT NULL DEFAULT 0,
    last_probe_at   TIMESTAMP,
    last_ok_at      TIMESTAMP,
    created_at      TIMESTAMP         NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP         NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT chk_llm_model_type CHECK (model_type IN ('chat', 'embedding', 'rerank', 'ocr'))
);

-- 系统模型别名。调用方只认这些名字，不认厂商模型名。
-- kind=chat 的别名由实施自定义（default、vision 为保留名），经模型网关转发；
-- embedding / rerank / ocr 是密钥包 inference 的固定键，别名必须与 kind 同名，因此天然各至多一行。
CREATE TABLE IF NOT EXISTS vast_cortex.vc_system_model (
    alias           VARCHAR(32) NOT NULL,
    kind            VARCHAR(16) NOT NULL,
    requires_vision BOOLEAN     NOT NULL DEFAULT FALSE,
    description     VARCHAR(128),
    model_id        VARCHAR(64),
    fallbacks       JSONB       NOT NULL DEFAULT '[]'::jsonb,
    updated_at      TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (alias),
    CONSTRAINT chk_vc_system_model_kind CHECK (kind IN ('chat', 'embedding', 'rerank', 'ocr')),
    CONSTRAINT chk_vc_system_model_inference_alias CHECK (kind = 'chat' OR alias = kind),
    CONSTRAINT chk_vc_system_model_vision_kind CHECK (kind = 'chat' OR requires_vision = FALSE),
    CONSTRAINT chk_vc_system_model_vision_alias CHECK (alias <> 'vision' OR requires_vision = TRUE)
);

-- 密钥配置版本。客户端带上当前 revision，未变返回空响应。
CREATE TABLE IF NOT EXISTS vast_cortex.vc_config_revision (
    id        INTEGER NOT NULL,
    revision  BIGINT  NOT NULL,
    PRIMARY KEY (id)
);

INSERT INTO vast_cortex.vc_config_revision (id, revision)
VALUES (1, 1);

-- 默认 share_config（global 可读占位）。JSON 对象字面量可作默认；占位字符串列不加 DEFAULT ''。
-- probe_*：探活结果列，摘要/原因可空（Vastbase Oracle 模式空串 ≡ NULL）。

CREATE TABLE IF NOT EXISTS vast_cortex.vc_remote_knowledge (
    id              VARCHAR(64)  NOT NULL,
    name            VARCHAR(128) NOT NULL,
    type            VARCHAR(32)  NOT NULL,
    base_url        TEXT         NOT NULL,
    api_key         TEXT         NOT NULL,
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    probe_status    VARCHAR(32)  NOT NULL DEFAULT 'UNPROBED',
    probe_summary   TEXT,
    probe_message   VARCHAR(512),
    probe_failures  INTEGER      NOT NULL DEFAULT 0,
    last_probe_at   TIMESTAMP,
    last_ok_at      TIMESTAMP,
    created_by      VARCHAR(64)  NOT NULL DEFAULT 'admin',
    share_config    JSONB        NOT NULL DEFAULT '{"version":2,"read_scope":{"access_level":"global","department_ids":[],"user_ids":[]},"manage_scope":null}'::jsonb,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT chk_vc_remote_knowledge_type CHECK (type = 'ragflow')
);

-- MCP 服务器。transport 为 http | sse；headers 与 api_key 可空。
CREATE TABLE IF NOT EXISTS vast_cortex.vc_remote_mcp (
    id              VARCHAR(64)  NOT NULL,
    name            VARCHAR(128) NOT NULL,
    description     TEXT,
    endpoint        TEXT         NOT NULL,
    protocol        VARCHAR(16)  NOT NULL,
    status          VARCHAR(16)  NOT NULL,
    timeout         INTEGER      NOT NULL,
    headers         TEXT,
    api_key         TEXT,
    probe_status    VARCHAR(32)  NOT NULL DEFAULT 'UNPROBED',
    probe_summary   TEXT,
    probe_message   VARCHAR(512),
    probe_failures  INTEGER      NOT NULL DEFAULT 0,
    last_probe_at   TIMESTAMP,
    last_ok_at      TIMESTAMP,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT chk_vc_remote_mcp_protocol CHECK (protocol IN ('http', 'sse')),
    CONSTRAINT chk_vc_remote_mcp_status CHECK (status IN ('enabled', 'disabled'))
);

-- 评测系统来源。本期只接受 langfuse，不转发 trace。
CREATE TABLE IF NOT EXISTS vast_cortex.vc_evaluation (
    id              VARCHAR(64)  NOT NULL,
    name            VARCHAR(128) NOT NULL,
    type            VARCHAR(32)  NOT NULL,
    base_url        TEXT         NOT NULL,
    public_key      TEXT,
    secret_key      TEXT,
    enabled         BOOLEAN      NOT NULL DEFAULT TRUE,
    probe_status    VARCHAR(32)  NOT NULL DEFAULT 'UNPROBED',
    probe_summary   TEXT,
    probe_message   VARCHAR(512),
    probe_failures  INTEGER      NOT NULL DEFAULT 0,
    last_probe_at   TIMESTAMP,
    last_ok_at      TIMESTAMP,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT chk_vc_evaluation_type CHECK (type = 'langfuse')
);

-- 控制台登录用户；业务面机器鉴权；JWT 与 LLM 加密主密钥。
-- 部门表须先于用户表（department_id FK）。
CREATE TABLE IF NOT EXISTS vast_cortex.vc_department (
    id          VARCHAR(64)  NOT NULL,
    name        VARCHAR(64)  NOT NULL,
    description TEXT,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_vc_department_name UNIQUE (name)
);

INSERT INTO vast_cortex.vc_department (id, name, description)
VALUES ('default', '默认', '平台默认部门（本期无管理面）')
ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS vast_cortex.vc_admin_user (
    id             VARCHAR(64)  NOT NULL,
    username       VARCHAR(64)  NOT NULL,
    password_hash  TEXT         NOT NULL,
    role           VARCHAR(16)  NOT NULL DEFAULT 'user',
    department_id  VARCHAR(64)  NOT NULL DEFAULT 'default',
    display_name   VARCHAR(128),
    status         VARCHAR(16)  NOT NULL DEFAULT 'active',
    deleted_at     TIMESTAMP,
    last_login_at  TIMESTAMP,
    created_at     TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_vc_admin_user_username UNIQUE (username),
    CONSTRAINT chk_vc_admin_user_role CHECK (role IN ('user', 'admin', 'superadmin')),
    CONSTRAINT chk_vc_admin_user_status CHECK (status IN ('active', 'disabled')),
    CONSTRAINT fk_vc_admin_user_department
        FOREIGN KEY (department_id) REFERENCES vast_cortex.vc_department (id)
);

CREATE TABLE IF NOT EXISTS vast_cortex.vc_api_key (
    id          VARCHAR(64)  NOT NULL,
    name        VARCHAR(128) NOT NULL,
    key_prefix  VARCHAR(32)  NOT NULL,
    key_plain   TEXT         NOT NULL,
    created_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT uq_vc_api_key_plain UNIQUE (key_plain),
    CONSTRAINT uq_vc_api_key_name UNIQUE (name)
);

CREATE TABLE IF NOT EXISTS vast_cortex.vc_auth_secret (
    id            VARCHAR(64)  NOT NULL,
    secret_value  TEXT         NOT NULL,
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

-- 默认管理员 admin / admin123（BCrypt）；生产请尽快改库中密码哈希。
INSERT INTO vast_cortex.vc_admin_user (id, username, password_hash, role, department_id, status)
VALUES (
    'admin',
    'admin',
    '$2a$10$GIJIUnb7dsuDEX9zd95.7.pTQW..oLjChFCxr49TcqyQ8AlY7xkqq',
    'superadmin',
    'default',
    'active'
);

-- 评测连接 ↔ API Key 项目名。未绑定则不对任何 runtime 可见。
CREATE TABLE IF NOT EXISTS vast_cortex.vc_evaluation_project (
    evaluation_id  VARCHAR(64)  NOT NULL,
    project_name   VARCHAR(128) NOT NULL,
    PRIMARY KEY (evaluation_id, project_name),
    CONSTRAINT fk_vc_evaluation_project_eval
        FOREIGN KEY (evaluation_id) REFERENCES vast_cortex.vc_evaluation (id)
        ON DELETE CASCADE,
    CONSTRAINT fk_vc_evaluation_project_project
        FOREIGN KEY (project_name) REFERENCES vast_cortex.vc_api_key (name)
        ON UPDATE CASCADE ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_vc_evaluation_project_name
    ON vast_cortex.vc_evaluation_project (project_name);

-- rag_index_meta（向量表 rag_vector_store 不在此创建）
CREATE TABLE IF NOT EXISTS vast_cortex.rag_index_meta (
    id               VARCHAR(32)  NOT NULL DEFAULT 'default',
    status           VARCHAR(16)  NOT NULL DEFAULT 'EMPTY',
    corpus_hash      VARCHAR(128),
    embed_model_id   VARCHAR(64),
    embed_dimensions INT,
    message          TEXT,
    updated_at       TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT chk_rag_index_status CHECK (
        status IN ('EMPTY', 'BUILDING', 'READY', 'DEGRADED', 'FAILED')
    )
);

-- 场景知识库注册表（BUNDLED + MANAGED）。chunk_policy_type 由应用层校验。
-- 开源版启动不种子 BUNDLED；origin 枚举与商业仓对齐保留。
CREATE TABLE IF NOT EXISTS vast_cortex.rag_corpus_definition (
    corpus_key          VARCHAR(31)  NOT NULL,
    display_name        VARCHAR(255) NOT NULL,
    description         TEXT,
    origin              VARCHAR(16)  NOT NULL,
    directory_name      VARCHAR(255) NOT NULL,
    filter_keys_json    TEXT         NOT NULL DEFAULT '[]',
    chunk_policy_type   VARCHAR(32)  NOT NULL,
    chunk_policy_params TEXT,
    top_k               INT          NOT NULL DEFAULT 0,
    document_count      INT          NOT NULL DEFAULT 0,
    enabled             BOOLEAN      NOT NULL DEFAULT TRUE,
    index_stale         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_by          VARCHAR(64)  NOT NULL DEFAULT 'admin',
    share_config        JSONB        NOT NULL DEFAULT '{"version":2,"read_scope":{"access_level":"global","department_ids":[],"user_ids":[]},"manage_scope":null}'::jsonb,
    created_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (corpus_key),
    CONSTRAINT chk_rag_corpus_origin CHECK (origin IN ('BUNDLED', 'MANAGED'))
);

CREATE INDEX IF NOT EXISTS idx_rag_corpus_definition_enabled
    ON vast_cortex.rag_corpus_definition (enabled);

-- AgentScope AgentState + 技能仓库。框架自动建表关闭（createIfNotExist=false）。
-- metadata_json 用 TEXT 而非 JSONB：框架 PostgresSkillRepository 按
-- INFORMATION_SCHEMA.COLUMNS.DATA_TYPE 探测列类型，仅认 {text, character varying, character}，
-- jsonb 不在支持集合内会退回 legacy 模式导致元数据永远不落库。
CREATE TABLE IF NOT EXISTS vast_cortex.vc_sessions (
    session_id VARCHAR(255) NOT NULL,
    state_key  VARCHAR(255) NOT NULL,
    item_index INT          NOT NULL DEFAULT 0,
    state_data TEXT,
    version    BIGINT       NOT NULL DEFAULT 0,
    created_at TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (session_id, state_key, item_index)
);

CREATE TABLE IF NOT EXISTS vast_cortex.vc_skills (
    id              BIGSERIAL PRIMARY KEY,
    name            VARCHAR(255) NOT NULL UNIQUE,
    description     TEXT,
    skill_content   TEXT,
    source          VARCHAR(255),
    metadata_json   TEXT,
    created_at      TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP    DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS vast_cortex.vc_skill_resources (
    id               BIGINT       NOT NULL,
    resource_path    VARCHAR(500),
    resource_content TEXT,
    created_at       TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    updated_at       TIMESTAMP    DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id, resource_path),
    FOREIGN KEY (id) REFERENCES vast_cortex.vc_skills (id) ON DELETE CASCADE
);

-- 控制台 Agents 会话展示层：与 vc_sessions（AgentScope AgentState）共用 client sessionId，职责分离。
-- agent_id / config_snapshot：编排 Agent 快照；source：console / ag-ui / agent-protocol。
CREATE TABLE IF NOT EXISTS vast_cortex.vc_agent_session (
    tenant_id       VARCHAR(64)  NOT NULL,
    user_id         VARCHAR(128) NOT NULL,
    session_id      VARCHAR(128) NOT NULL,
    title           VARCHAR(255),
    preview         VARCHAR(255),
    scenario_id     VARCHAR(64),
    model_id        VARCHAR(64),
    agent_id        VARCHAR(64),
    config_snapshot JSONB,
    source          VARCHAR(16)  NOT NULL DEFAULT 'console',
    pinned          BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (tenant_id, user_id, session_id)
);

CREATE INDEX IF NOT EXISTS idx_vc_agent_session_owner_order
    ON vast_cortex.vc_agent_session (tenant_id, user_id, pinned DESC, updated_at DESC);

CREATE INDEX IF NOT EXISTS idx_vc_agent_session_owner_source_order
    ON vast_cortex.vc_agent_session (tenant_id, user_id, source, pinned DESC, updated_at DESC);

CREATE TABLE IF NOT EXISTS vast_cortex.vc_agent_message (
    id            BIGSERIAL,
    tenant_id     VARCHAR(64)  NOT NULL,
    user_id       VARCHAR(128) NOT NULL,
    session_id    VARCHAR(128) NOT NULL,
    role          VARCHAR(16)  NOT NULL,
    content       TEXT,
    thinking_ms   INT,
    tool_steps    JSONB        NOT NULL DEFAULT '[]'::jsonb,
    scenario_id   VARCHAR(64),
    model_id      VARCHAR(64),
    finish_reason VARCHAR(16),
    error_code    VARCHAR(64),
    error_message TEXT,
    created_at    TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    CONSTRAINT chk_vc_agent_message_role CHECK (role IN ('user', 'assistant')),
    CONSTRAINT fk_vc_agent_message_session
        FOREIGN KEY (tenant_id, user_id, session_id)
        REFERENCES vast_cortex.vc_agent_session (tenant_id, user_id, session_id)
        ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_vc_agent_message_session_order
    ON vast_cortex.vc_agent_message (tenant_id, user_id, session_id, id);

-- Agent 定义：id 即对外 agent_id / slug
CREATE TABLE IF NOT EXISTS vast_cortex.vc_agent_definition (
    id           VARCHAR(64)  NOT NULL,
    name         VARCHAR(128) NOT NULL,
    description  TEXT,
    enabled      BOOLEAN      NOT NULL DEFAULT TRUE,
    config_json  JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_by   VARCHAR(128),
    updated_by   VARCHAR(128),
    created_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at   TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id)
);

CREATE INDEX IF NOT EXISTS idx_vc_agent_definition_enabled
    ON vast_cortex.vc_agent_definition (enabled, updated_at DESC);

-- 项目（≡ API Key，vc_api_key.name）与资源的关联。
--   生效覆盖：vc_project_chat_override / vc_project_inference_override
--   仅登记标注：vc_knowledge_project / vc_mcp_project
-- 本组表刻意使用外键级联：删 Key / 删资源时关联必然清理。

CREATE TABLE IF NOT EXISTS vast_cortex.vc_project_chat_override (
    project_name VARCHAR(128) NOT NULL,
    alias        VARCHAR(32)  NOT NULL,
    target_alias VARCHAR(32)  NOT NULL,
    PRIMARY KEY (project_name, alias),
    CONSTRAINT chk_vc_project_chat_override_alias CHECK (alias IN ('default', 'vision')),
    CONSTRAINT fk_vc_project_chat_override_project
        FOREIGN KEY (project_name) REFERENCES vast_cortex.vc_api_key (name)
        ON UPDATE CASCADE ON DELETE CASCADE
);

-- target_alias / model_id 刻意不加外键：覆盖失效时矩阵可见可修，不静默回退全局。

CREATE TABLE IF NOT EXISTS vast_cortex.vc_project_inference_override (
    project_name VARCHAR(128) NOT NULL,
    kind         VARCHAR(16)  NOT NULL,
    model_id     VARCHAR(64)  NOT NULL,
    PRIMARY KEY (project_name, kind),
    CONSTRAINT chk_vc_project_inference_override_kind CHECK (kind IN ('embedding', 'rerank', 'ocr')),
    CONSTRAINT fk_vc_project_inference_override_project
        FOREIGN KEY (project_name) REFERENCES vast_cortex.vc_api_key (name)
        ON UPDATE CASCADE ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS vast_cortex.vc_knowledge_project (
    knowledge_id VARCHAR(64)  NOT NULL,
    project_name VARCHAR(128) NOT NULL,
    PRIMARY KEY (knowledge_id, project_name),
    CONSTRAINT fk_vc_knowledge_project_knowledge
        FOREIGN KEY (knowledge_id) REFERENCES vast_cortex.vc_remote_knowledge (id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_vc_knowledge_project_project
        FOREIGN KEY (project_name) REFERENCES vast_cortex.vc_api_key (name)
        ON UPDATE CASCADE ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_vc_knowledge_project_project
    ON vast_cortex.vc_knowledge_project (project_name);

CREATE TABLE IF NOT EXISTS vast_cortex.vc_mcp_project (
    mcp_id       VARCHAR(64)  NOT NULL,
    project_name VARCHAR(128) NOT NULL,
    PRIMARY KEY (mcp_id, project_name),
    CONSTRAINT fk_vc_mcp_project_mcp
        FOREIGN KEY (mcp_id) REFERENCES vast_cortex.vc_remote_mcp (id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    CONSTRAINT fk_vc_mcp_project_project
        FOREIGN KEY (project_name) REFERENCES vast_cortex.vc_api_key (name)
        ON UPDATE CASCADE ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS idx_vc_mcp_project_project
    ON vast_cortex.vc_mcp_project (project_name);

-- 运行时动态配置（场景级 KV，value 为该场景配置集合的 JSONB）。
-- scope 按域.场景命名防跨域撞名；JSON 内缺字段 = 跟随环境变量默认。
CREATE TABLE IF NOT EXISTS vast_cortex.vc_runtime_setting (
    scope       VARCHAR(64)  NOT NULL,
    value       JSONB        NOT NULL,
    updated_at  TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (scope)
);
