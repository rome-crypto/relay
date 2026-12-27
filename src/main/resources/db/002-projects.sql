CREATE TABLE project (
    id TEXT PRIMARY KEY NOT NULL,
    owner TEXT NOT NULL REFERENCES owner(username),
    path TEXT NOT NULL,
    UNIQUE (owner, path)
);
ALTER TABLE terminal_session ADD COLUMN project_id TEXT REFERENCES project(id) ON DELETE SET NULL;
