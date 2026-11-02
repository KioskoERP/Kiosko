-- Room/SQLite local-only briefing state. Section content and briefing messages stay on device.
PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS briefing_preferences_local (
  user_id TEXT NOT NULL,
  app_key TEXT NOT NULL CHECK (app_key IN ('kiosko','bootik','zipple','naxa_services','cotiz','loyable','naxa_hotel')),
  morning_enabled INTEGER NOT NULL DEFAULT 1 CHECK (morning_enabled IN (0,1)),
  morning_time TEXT NOT NULL DEFAULT '07:00',
  evening_enabled INTEGER NOT NULL DEFAULT 1 CHECK (evening_enabled IN (0,1)),
  evening_time TEXT NOT NULL DEFAULT '18:00',
  timezone TEXT NOT NULL DEFAULT 'Africa/Douala',
  locale TEXT NOT NULL DEFAULT 'fr' CHECK (locale IN ('fr','en')),
  updated_at_epoch_ms INTEGER NOT NULL,
  pending_sync INTEGER NOT NULL DEFAULT 0 CHECK (pending_sync IN (0,1)),
  PRIMARY KEY(user_id, app_key),
  CHECK (morning_time GLOB '[01][0-9]:[0-5][0-9]' OR morning_time GLOB '2[0-3]:[0-5][0-9]'),
  CHECK (evening_time GLOB '[01][0-9]:[0-5][0-9]' OR evening_time GLOB '2[0-3]:[0-5][0-9]')
);

CREATE TABLE IF NOT EXISTS whatsapp_templates_local (
  user_id TEXT NOT NULL,
  app_key TEXT NOT NULL CHECK (app_key IN ('kiosko','bootik','zipple','naxa_services','cotiz','loyable','naxa_hotel')),
  template_key TEXT NOT NULL CHECK (template_key IN ('payment_reminder','morning_briefing','evening_briefing')),
  locale TEXT NOT NULL CHECK (locale IN ('fr','en')),
  body_template TEXT NOT NULL CHECK (length(trim(body_template)) BETWEEN 1 AND 4096),
  updated_at_epoch_ms INTEGER NOT NULL,
  pending_sync INTEGER NOT NULL DEFAULT 1 CHECK (pending_sync IN (0,1)),
  PRIMARY KEY(user_id, app_key, template_key, locale)
);

CREATE TABLE IF NOT EXISTS briefing_sections_local (
  user_id TEXT NOT NULL,
  app_key TEXT NOT NULL CHECK (app_key IN ('kiosko','bootik','zipple','naxa_services','cotiz','loyable','naxa_hotel')),
  section_key TEXT NOT NULL,
  category TEXT NOT NULL CHECK (category IN ('key_metrics','alerts','tasks','deadlines')),
  title_key TEXT NOT NULL,
  items_json TEXT NOT NULL,
  section_order INTEGER NOT NULL DEFAULT 0,
  updated_at_epoch_ms INTEGER NOT NULL,
  PRIMARY KEY(user_id, app_key, section_key)
);
CREATE INDEX IF NOT EXISTS briefing_sections_scope_order_idx
  ON briefing_sections_local(user_id, app_key, section_order);

CREATE TABLE IF NOT EXISTS briefing_runs_local (
  run_key TEXT NOT NULL PRIMARY KEY,
  user_id TEXT NOT NULL,
  app_key TEXT NOT NULL,
  kind TEXT NOT NULL CHECK (kind IN ('morning','evening')),
  local_date TEXT NOT NULL,
  state TEXT NOT NULL CHECK (state IN ('processing','completed','failed')),
  lease_until_epoch_ms INTEGER NOT NULL,
  completed_at_epoch_ms INTEGER
);
CREATE INDEX IF NOT EXISTS briefing_runs_scope_date_idx
  ON briefing_runs_local(user_id, app_key, local_date);
