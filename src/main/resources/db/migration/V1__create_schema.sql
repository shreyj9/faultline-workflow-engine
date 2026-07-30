CREATE TABLE workflows (
    id BINARY(16) NOT NULL PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL UNIQUE,
    status VARCHAR(32) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE workflow_tasks (
    id BINARY(16) NOT NULL PRIMARY KEY,
    workflow_id BINARY(16) NOT NULL,
    task_key VARCHAR(120) NOT NULL,
    task_type VARCHAR(80) NOT NULL,
    payload LONGTEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    max_attempts INT NOT NULL,
    attempt_count INT NOT NULL,
    next_attempt_at TIMESTAMP(6) NULL,
    result LONGTEXT NULL,
    error LONGTEXT NULL,
    created_at TIMESTAMP(6) NOT NULL,
    updated_at TIMESTAMP(6) NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_task_workflow FOREIGN KEY (workflow_id) REFERENCES workflows(id) ON DELETE CASCADE,
    CONSTRAINT uk_workflow_task_key UNIQUE (workflow_id, task_key)
);
CREATE INDEX idx_task_dispatch ON workflow_tasks (status, next_attempt_at, created_at);

CREATE TABLE task_dependencies (
    id BINARY(16) NOT NULL PRIMARY KEY,
    task_id BINARY(16) NOT NULL,
    depends_on_task_id BINARY(16) NOT NULL,
    CONSTRAINT fk_dependency_task FOREIGN KEY (task_id) REFERENCES workflow_tasks(id) ON DELETE CASCADE,
    CONSTRAINT fk_dependency_parent FOREIGN KEY (depends_on_task_id) REFERENCES workflow_tasks(id) ON DELETE CASCADE,
    CONSTRAINT uk_task_dependency UNIQUE (task_id, depends_on_task_id)
);

CREATE TABLE workflow_events (
    id BINARY(16) NOT NULL PRIMARY KEY,
    workflow_id BINARY(16) NOT NULL,
    task_id BINARY(16) NULL,
    event_type VARCHAR(48) NOT NULL,
    message VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL
);
CREATE INDEX idx_event_workflow_created ON workflow_events (workflow_id, created_at);
