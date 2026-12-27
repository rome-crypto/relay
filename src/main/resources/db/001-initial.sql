CREATE TABLE owner (
    username TEXT PRIMARY KEY NOT NULL CHECK (username = 'owner'),
    password_hash TEXT NOT NULL
);
CREATE TABLE terminal_session (
    id TEXT PRIMARY KEY NOT NULL,
    owner TEXT NOT NULL REFERENCES owner(username),
    name TEXT NOT NULL,
    created_at TEXT NOT NULL
);
CREATE INDEX terminal_session_owner ON terminal_session (owner, created_at);
