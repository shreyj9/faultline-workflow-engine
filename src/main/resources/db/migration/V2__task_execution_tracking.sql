ALTER TABLE workflow_tasks
    ADD COLUMN execution_token VARCHAR(36) NULL,
    ADD COLUMN execution_deadline TIMESTAMP(6) NULL;

CREATE INDEX idx_task_execution_deadline
    ON workflow_tasks (status, execution_deadline);
