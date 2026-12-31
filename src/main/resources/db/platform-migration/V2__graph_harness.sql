-- d:\myproject\multi-agent-platform\src\main\resources\db\platform-migration\V2__graph_harness.sql
CREATE TABLE research_document (
    id         VARCHAR(64)  PRIMARY KEY,
    tenant_id  VARCHAR(64)  NOT NULL,
    file_name  VARCHAR(500) NOT NULL,
    modality   VARCHAR(32)  NOT NULL,
    status     VARCHAR(32)  NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL,
    original_bytes BYTEA
);
CREATE INDEX idx_research_document_tenant ON research_document (tenant_id, id);

CREATE TABLE research_chunk (
    chunk_id       VARCHAR(64) PRIMARY KEY,
    tenant_id      VARCHAR(64) NOT NULL,
    document_id    VARCHAR(64) NOT NULL REFERENCES research_document (id),
    heading_path   VARCHAR(1000),
    content        TEXT NOT NULL,
    position_start INTEGER NOT NULL,
    position_end   INTEGER NOT NULL,
    modality       VARCHAR(32) NOT NULL,
    table_header   TEXT,
    chunk_index    INTEGER NOT NULL
);
CREATE INDEX idx_research_chunk_tenant_doc ON research_chunk (tenant_id, document_id, chunk_index);

CREATE TABLE research_evidence (
    tenant_id       VARCHAR(64) NOT NULL,
    chunk_id        VARCHAR(64) NOT NULL,
    evidence_number BIGINT NOT NULL,
    CONSTRAINT pk_research_evidence PRIMARY KEY (tenant_id, chunk_id),
    CONSTRAINT uq_research_evidence_number UNIQUE (tenant_id, evidence_number)
);

CREATE TABLE research_task (
    task_id       VARCHAR(64) PRIMARY KEY,
    tenant_id     VARCHAR(64) NOT NULL,
    question      TEXT NOT NULL,
    status        VARCHAR(32) NOT NULL,
    current_step  VARCHAR(500),
    lease_owner   VARCHAR(200),
    heartbeat_at  TIMESTAMPTZ,
    applied_steps TEXT,
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_research_task_tenant ON research_task (tenant_id, task_id);

CREATE TABLE research_report (
    report_id            VARCHAR(64) PRIMARY KEY,
    tenant_id            VARCHAR(64) NOT NULL,
    title                VARCHAR(500) NOT NULL,
    status               VARCHAR(32) NOT NULL,
    attempts             INTEGER NOT NULL,
    fields_json          TEXT NOT NULL,
    errors_json          TEXT NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL,
    updated_at           TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_research_report_tenant ON research_report (tenant_id, report_id);

CREATE TABLE graph_candidate (
    id            VARCHAR(64) PRIMARY KEY,
    tenant_id     VARCHAR(64) NOT NULL,
    task_id       VARCHAR(64),
    chunk_id      VARCHAR(64) NOT NULL,
    kind          VARCHAR(32) NOT NULL,
    entity_name   VARCHAR(500),
    entity_type   VARCHAR(200),
    source_name   VARCHAR(500),
    target_name   VARCHAR(500),
    relation_type VARCHAR(200),
    evidence_id   VARCHAR(64),
    verdict       VARCHAR(32) NOT NULL,
    reasons_json  TEXT NOT NULL,
    created_at    TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_graph_candidate_tenant_task ON graph_candidate (tenant_id, task_id);
