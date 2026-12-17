-- Existing workspace-scoped secrets cannot be reassigned safely because one key
-- may have authorized events across multiple projects. Invalidate all legacy keys.
DELETE FROM api_keys;

ALTER TABLE api_keys DROP CONSTRAINT fk_api_keys_workspace;
ALTER TABLE api_keys DROP COLUMN workspace_id;
ALTER TABLE api_keys ADD COLUMN project_id UUID NOT NULL;

ALTER TABLE api_keys
    ADD CONSTRAINT fk_api_keys_project
    FOREIGN KEY (project_id) REFERENCES projects(id) ON DELETE CASCADE;

CREATE INDEX idx_api_keys_project_id ON api_keys(project_id);
