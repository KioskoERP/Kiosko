-- Prompt 0.5 — SQLite/Room device outbox. Never apply to PostgreSQL.
PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS sync_queue (
  operation_id TEXT PRIMARY KEY NOT NULL, -- UUID generated once; never regenerated on retry
  organization_id TEXT NOT NULL,
  outlet_id TEXT,
  device_id TEXT NOT NULL,
  app_key TEXT NOT NULL CHECK (app_key IN ('kiosko','bootik','zipple','naxa_services','cotiz','loyable','naxa_hotel')),
  entity_type TEXT NOT NULL,
  entity_local_id TEXT NOT NULL,
  entity_key TEXT NOT NULL,
  operation_type TEXT NOT NULL CHECK (operation_type IN ('insert','update','delete','append_correction')),
  payload_json TEXT NOT NULL, -- business fields only; no raw SMS, PIN, OTP, password, token or provider secret
  base_server_version INTEGER,
  created_at_device TEXT NOT NULL, -- UTC ISO-8601; informational only, never used for winner selection
  correction_of TEXT,
  correction_reason TEXT,
  immutable_source INTEGER NOT NULL DEFAULT 0 CHECK (immutable_source IN (0,1)),
  status TEXT NOT NULL DEFAULT 'pending' CHECK (status IN ('pending','processing','succeeded','retry','conflict','dead_letter')),
  attempts INTEGER NOT NULL DEFAULT 0 CHECK (attempts >= 0),
  next_attempt_at TEXT,
  processing_lease_until TEXT,
  last_error_code TEXT, -- stable sanitized code only
  server_record_id TEXT,
  server_version INTEGER,
  server_created_at TEXT,
  server_payload_json TEXT,
  completed_at TEXT,
  CHECK (
    (operation_type = 'append_correction' AND correction_of IS NOT NULL AND length(trim(coalesce(correction_reason,''))) > 0)
    OR
    (operation_type <> 'append_correction' AND correction_of IS NULL AND correction_reason IS NULL)
  )
);

CREATE INDEX IF NOT EXISTS sync_queue_ready_idx
  ON sync_queue(status,next_attempt_at,created_at_device);
CREATE INDEX IF NOT EXISTS sync_queue_entity_idx
  ON sync_queue(app_key,entity_type,entity_key,created_at_device);
CREATE INDEX IF NOT EXISTS sync_queue_org_app_idx
  ON sync_queue(organization_id,app_key,status,created_at_device);

CREATE TABLE IF NOT EXISTS sync_clock_checkpoint (
  singleton_id INTEGER PRIMARY KEY NOT NULL CHECK (singleton_id = 1),
  server_time_epoch_ms INTEGER NOT NULL,
  elapsed_realtime_ms INTEGER NOT NULL,
  wall_time_epoch_ms INTEGER NOT NULL,
  recorded_at TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS sync_clock_guard (
  singleton_id INTEGER PRIMARY KEY NOT NULL CHECK (singleton_id = 1),
  last_observed_wall_ms INTEGER NOT NULL,
  updated_at TEXT NOT NULL
);

-- One isolated local cache table per product. Product prompts add typed columns
-- in their own table migrations; this common layer stores versioned JSON records.
CREATE TABLE IF NOT EXISTS kiosko_records (
  id TEXT PRIMARY KEY NOT NULL, organization_id TEXT NOT NULL, outlet_id TEXT,
  entity_type TEXT NOT NULL, payload_json TEXT NOT NULL, server_version INTEGER NOT NULL DEFAULT 0,
  server_created_at TEXT, updated_at TEXT NOT NULL, deleted_at TEXT,
  immutable_source INTEGER NOT NULL DEFAULT 0 CHECK (immutable_source IN (0,1))
);
CREATE TABLE IF NOT EXISTS bootik_records (
  id TEXT PRIMARY KEY NOT NULL, organization_id TEXT NOT NULL, outlet_id TEXT,
  entity_type TEXT NOT NULL, payload_json TEXT NOT NULL, server_version INTEGER NOT NULL DEFAULT 0,
  server_created_at TEXT, updated_at TEXT NOT NULL, deleted_at TEXT,
  immutable_source INTEGER NOT NULL DEFAULT 0 CHECK (immutable_source IN (0,1))
);
CREATE TABLE IF NOT EXISTS zipple_records (
  id TEXT PRIMARY KEY NOT NULL, organization_id TEXT NOT NULL, outlet_id TEXT,
  entity_type TEXT NOT NULL, payload_json TEXT NOT NULL, server_version INTEGER NOT NULL DEFAULT 0,
  server_created_at TEXT, updated_at TEXT NOT NULL, deleted_at TEXT,
  immutable_source INTEGER NOT NULL DEFAULT 0 CHECK (immutable_source IN (0,1))
);
CREATE TABLE IF NOT EXISTS naxa_services_records (
  id TEXT PRIMARY KEY NOT NULL, organization_id TEXT NOT NULL, outlet_id TEXT,
  entity_type TEXT NOT NULL, payload_json TEXT NOT NULL, server_version INTEGER NOT NULL DEFAULT 0,
  server_created_at TEXT, updated_at TEXT NOT NULL, deleted_at TEXT,
  immutable_source INTEGER NOT NULL DEFAULT 0 CHECK (immutable_source IN (0,1))
);
CREATE TABLE IF NOT EXISTS cotiz_records (
  id TEXT PRIMARY KEY NOT NULL, organization_id TEXT NOT NULL, outlet_id TEXT,
  entity_type TEXT NOT NULL, payload_json TEXT NOT NULL, server_version INTEGER NOT NULL DEFAULT 0,
  server_created_at TEXT, updated_at TEXT NOT NULL, deleted_at TEXT,
  immutable_source INTEGER NOT NULL DEFAULT 0 CHECK (immutable_source IN (0,1))
);
CREATE TABLE IF NOT EXISTS loyable_records (
  id TEXT PRIMARY KEY NOT NULL, organization_id TEXT NOT NULL, outlet_id TEXT,
  entity_type TEXT NOT NULL, payload_json TEXT NOT NULL, server_version INTEGER NOT NULL DEFAULT 0,
  server_created_at TEXT, updated_at TEXT NOT NULL, deleted_at TEXT,
  immutable_source INTEGER NOT NULL DEFAULT 0 CHECK (immutable_source IN (0,1))
);
CREATE TABLE IF NOT EXISTS naxa_hotel_records (
  id TEXT PRIMARY KEY NOT NULL, organization_id TEXT NOT NULL, outlet_id TEXT,
  entity_type TEXT NOT NULL, payload_json TEXT NOT NULL, server_version INTEGER NOT NULL DEFAULT 0,
  server_created_at TEXT, updated_at TEXT NOT NULL, deleted_at TEXT,
  immutable_source INTEGER NOT NULL DEFAULT 0 CHECK (immutable_source IN (0,1))
);
