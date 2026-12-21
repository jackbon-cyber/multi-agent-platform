-- d:\myproject\multi-agent-platform\src\main\resources\db\migration\V1__create_agent_tables.sql
CREATE TABLE agent_definition (
    id           VARCHAR(64)  PRIMARY KEY,
    tenant_id    VARCHAR(64)  NOT NULL,
    name         VARCHAR(200) NOT NULL,
    description  VARCHAR(2000),
    created_at   TIMESTAMPTZ  NOT NULL,
    updated_at   TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_agent_definition_tenant_name UNIQUE (tenant_id, name)
);
CREATE INDEX idx_agent_definition_tenant ON agent_definition (tenant_id, id);

CREATE TABLE agent_version (
    definition_id  VARCHAR(64)  NOT NULL REFERENCES agent_definition (id),
    tenant_id      VARCHAR(64)  NOT NULL,
    version_number INTEGER      NOT NULL,
    instruction    TEXT         NOT NULL,
    created_at     TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (definition_id, version_number)
);
CREATE INDEX idx_agent_version_tenant ON agent_version (tenant_id, definition_id);

CREATE TABLE agent_session (
    id             VARCHAR(64) PRIMARY KEY,
    tenant_id      VARCHAR(64) NOT NULL,
    definition_id  VARCHAR(64) NOT NULL,
    version_number INTEGER     NOT NULL,
    state          VARCHAR(32) NOT NULL,
    created_at     TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_agent_session_tenant ON agent_session (tenant_id, id);

CREATE TABLE session_event (
    session_id VARCHAR(64) NOT NULL REFERENCES agent_session (id),
    sequence   BIGINT      NOT NULL,
    type       VARCHAR(32) NOT NULL,
    content    TEXT        NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (session_id, sequence)
);
