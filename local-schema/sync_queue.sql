-- SQLite local outbox; draft for Prompt 0.2.
PRAGMA foreign_keys = ON;
CREATE TABLE IF NOT EXISTS sync_queue (id INTEGER PRIMARY KEY AUTOINCREMENT, mutation_id TEXT NOT NULL UNIQUE, organization_id TEXT NOT NULL, entity_type TEXT NOT NULL, entity_id TEXT, operation TEXT NOT NULL CHECK (operation IN ('insert','update','delete')), payload_json TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','processing','synced','failed','conflict')), attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0), created_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, updated_at TEXT NOT NULL DEFAULT CURRENT_TIMESTAMP, last_error TEXT);
CREATE INDEX IF NOT EXISTS sync_queue_status_created_idx ON sync_queue(status,created_at);
