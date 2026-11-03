"""Executable reference model for Kiosko Prompt 0.6 notifications.

SQLite models only; PostgreSQL/RLS and Android platform behavior have separate contracts.
"""
from __future__ import annotations

import json
import re
import sqlite3
from dataclasses import dataclass
from datetime import datetime
from typing import Any
from zoneinfo import ZoneInfo

APPS = {"kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"}
CATEGORIES = {"critical", "operations", "subscription", "information", "ai_coaching"}
STATUS_RANK = {"created": 0, "sent": 1, "received": 2, "read": 3, "action_done": 4}
SENSITIVE_KEY = re.compile(r"password|passwd|secret|token|pin|otp|sms|phone|email|authorization|credential", re.I)
SENSITIVE_WHATSAPP_TEXT = re.compile(r"\b(?:password|mot de passe|otp|pin|code secret|code de verification|code de vérification|code de confirmation|code de connexion|access token|token)\b|\b(?:code|otp|pin)\s*[:#-]?\s*\d{4,8}\b|\b(?:verification|confirmation|login|security|temporary)\s+code\b", re.I)


@dataclass(frozen=True)
class Notification:
    notification_id: str
    user_id: str
    app_key: str
    event_key: str
    category: str
    title_key: str
    body_key: str
    critical: bool = False
    action_key: str | None = None
    action_payload: dict[str, Any] | None = None


@dataclass(frozen=True)
class ReceiveResult:
    inserted: bool
    should_alert: bool
    source: str


class NotificationEngine:
    def __init__(self, connection: sqlite3.Connection | None = None):
        self.db = connection or sqlite3.connect(":memory:")
        self.db.row_factory = sqlite3.Row
        self.db.executescript(
            """
            PRAGMA foreign_keys=ON;
            CREATE TABLE IF NOT EXISTS local_notifications (
                id TEXT PRIMARY KEY, user_id TEXT NOT NULL, app_key TEXT NOT NULL,
                event_key TEXT NOT NULL, category TEXT NOT NULL, title_key TEXT NOT NULL,
                body_key TEXT NOT NULL, critical INTEGER NOT NULL DEFAULT 0,
                action_key TEXT, action_payload TEXT NOT NULL DEFAULT '{}',
                source TEXT NOT NULL, status TEXT NOT NULL DEFAULT 'created',
                created_at TEXT NOT NULL, read_at TEXT, action_done_at TEXT,
                UNIQUE(user_id, app_key, event_key)
            );
            CREATE TABLE IF NOT EXISTS notification_preferences (
                user_id TEXT NOT NULL, app_key TEXT NOT NULL, category TEXT NOT NULL,
                enabled INTEGER NOT NULL DEFAULT 1, quiet_start TEXT, quiet_end TEXT,
                timezone TEXT NOT NULL DEFAULT 'Africa/Douala',
                updated_at INTEGER NOT NULL DEFAULT 0,
                pending_sync INTEGER NOT NULL DEFAULT 0 CHECK(pending_sync IN (0,1)),
                PRIMARY KEY(user_id, app_key, category)
            );
            CREATE TABLE IF NOT EXISTS alert_threshold_state (
                metric_key TEXT PRIMARY KEY, active INTEGER NOT NULL,
                rearm_sequence INTEGER NOT NULL, updated_at TEXT NOT NULL
            );
            CREATE TABLE IF NOT EXISTS notification_deliveries (
                notification_id TEXT NOT NULL, device_id TEXT NOT NULL, state TEXT NOT NULL,
                attempts INTEGER NOT NULL DEFAULT 0, next_attempt_at TEXT,
                PRIMARY KEY(notification_id, device_id)
            );
            CREATE TABLE IF NOT EXISTS device_tokens (
                device_id TEXT PRIMARY KEY, user_id TEXT NOT NULL,
                fcm_token TEXT, enabled INTEGER NOT NULL DEFAULT 1,
                updated_at TEXT NOT NULL
            );
            """
        )

    @staticmethod
    def _now(value: datetime | None) -> datetime:
        result = value or datetime.now().astimezone()
        if result.tzinfo is None:
            raise ValueError("Timestamp must be timezone-aware")
        return result

    @staticmethod
    def _quiet(preference: sqlite3.Row | None, now: datetime) -> bool:
        if not preference or not preference["quiet_start"] or not preference["quiet_end"]:
            return False
        start, end = preference["quiet_start"], preference["quiet_end"]
        if start == end:
            return False
        local = now.astimezone(ZoneInfo(preference["timezone"])).strftime("%H:%M")
        if start < end:
            return start <= local < end
        return local >= start or local < end

    def set_preference(
        self, user_id: str, app_key: str, category: str, enabled: bool = True,
        quiet_start: str | None = None, quiet_end: str | None = None,
        timezone: str = "Africa/Douala", at: datetime | None = None,
    ) -> None:
        if app_key not in APPS or category not in CATEGORIES:
            raise ValueError("Unsupported app or notification category")
        if category == "critical" and not enabled:
            raise ValueError("Critical notifications cannot be disabled")
        if bool(quiet_start) != bool(quiet_end):
            raise ValueError("Quiet hours require both start and end")
        if timezone:
            ZoneInfo(timezone)
        self.db.execute(
            """INSERT INTO notification_preferences
            (user_id,app_key,category,enabled,quiet_start,quiet_end,timezone,updated_at,pending_sync)
            VALUES(?,?,?,?,?,?,?,?,1)
            ON CONFLICT(user_id,app_key,category) DO UPDATE SET
              enabled=excluded.enabled, quiet_start=excluded.quiet_start,
              quiet_end=excluded.quiet_end, timezone=excluded.timezone,
              updated_at=excluded.updated_at, pending_sync=1""",
            (user_id, app_key, category, int(enabled), quiet_start, quiet_end, timezone,
             int(self._now(at).timestamp() * 1000)),
        )
        self.db.commit()

    def apply_server_preference(
        self, user_id: str, app_key: str, category: str, enabled: bool,
        quiet_start: str | None, quiet_end: str | None, timezone: str,
        updated_at: int,
    ) -> bool:
        if app_key not in APPS or category not in CATEGORIES or updated_at < 0:
            raise ValueError("Invalid server preference")
        if category == "critical" and not enabled:
            raise ValueError("Critical notifications cannot be disabled")
        if bool(quiet_start) != bool(quiet_end):
            raise ValueError("Quiet hours require both start and end")
        ZoneInfo(timezone)
        self.db.execute(
            """INSERT INTO notification_preferences
            (user_id,app_key,category,enabled,quiet_start,quiet_end,timezone,updated_at,pending_sync)
            VALUES(?,?,?,?,?,?,?,?,0)
            ON CONFLICT(user_id,app_key,category) DO UPDATE SET
              enabled=excluded.enabled, quiet_start=excluded.quiet_start,
              quiet_end=excluded.quiet_end, timezone=excluded.timezone,
              updated_at=excluded.updated_at, pending_sync=0
            WHERE notification_preferences.pending_sync=0
              AND excluded.updated_at >= notification_preferences.updated_at""",
            (user_id, app_key, category, int(enabled), quiet_start, quiet_end, timezone, updated_at),
        )
        changed = self.db.execute("SELECT changes()").fetchone()[0] == 1
        self.db.commit()
        return changed

    def mark_preference_synced(self, user_id: str, app_key: str, category: str,
                               submitted_at: int, server_updated_at: int) -> bool:
        cur = self.db.execute(
            """UPDATE notification_preferences SET pending_sync=0, updated_at=?
            WHERE user_id=? AND app_key=? AND category=? AND pending_sync=1 AND updated_at=?""",
            (server_updated_at, user_id, app_key, category, submitted_at),
        )
        self.db.commit()
        return cur.rowcount == 1

    def receive(self, event: Notification, online: bool, at: datetime | None = None) -> ReceiveResult:
        if event.app_key not in APPS or event.category not in CATEGORIES:
            raise ValueError("Unsupported notification app or category")
        if not event.event_key or len(event.event_key) > 200 or "\n" in event.event_key:
            raise ValueError("Invalid event key")
        payload = event.action_payload or {}
        if not isinstance(payload, dict):
            raise ValueError("Action payload must be an object")
        if any(SENSITIVE_KEY.search(key) for key in payload):
            raise ValueError("Sensitive values must not be part of notification payload")
        now = self._now(at)
        source = "server" if online else "local"
        cur = self.db.execute(
            """INSERT OR IGNORE INTO local_notifications
            (id,user_id,app_key,event_key,category,title_key,body_key,critical,action_key,action_payload,source,created_at)
            VALUES(?,?,?,?,?,?,?,?,?,?,?,?)""",
            (event.notification_id, event.user_id, event.app_key, event.event_key, event.category,
             event.title_key, event.body_key, int(event.critical or event.category == "critical"),
             event.action_key, json.dumps(payload, separators=(",", ":")), source, now.isoformat()),
        )
        self.db.commit()
        inserted = cur.rowcount == 1
        if not inserted:
            return ReceiveResult(False, False, source)
        preference = self.db.execute(
            """SELECT * FROM notification_preferences
            WHERE user_id=? AND app_key=? AND category=?""",
            (event.user_id, event.app_key, event.category),
        ).fetchone()
        critical = event.critical or event.category == "critical"
        should_alert = critical or (preference is None or bool(preference["enabled"])) and not self._quiet(preference, now)
        return ReceiveResult(True, should_alert, source)

    def set_threshold(self, metric_key: str, above: bool, at: datetime | None = None) -> tuple[bool, str | None, int]:
        if not metric_key or len(metric_key) > 120:
            raise ValueError("Invalid metric key")
        now = self._now(at).isoformat()
        previous = self.db.execute("SELECT * FROM alert_threshold_state WHERE metric_key=?", (metric_key,)).fetchone()
        was_active = bool(previous["active"]) if previous else False
        sequence = int(previous["rearm_sequence"]) if previous else 0
        crossing = above and not was_active
        if crossing:
            sequence += 1
        self.db.execute(
            """INSERT INTO alert_threshold_state VALUES(?,?,?,?)
            ON CONFLICT(metric_key) DO UPDATE SET active=excluded.active,
              rearm_sequence=excluded.rearm_sequence, updated_at=excluded.updated_at""",
            (metric_key, int(above), sequence, now),
        )
        self.db.commit()
        return crossing, f"threshold:{metric_key}:{sequence}" if crossing else None, sequence

    def update_status(self, notification_id: str, state: str, at: datetime | None = None) -> str:
        if state not in STATUS_RANK:
            raise ValueError("Unsupported notification status")
        row = self.db.execute("SELECT status FROM local_notifications WHERE id=?", (notification_id,)).fetchone()
        if row is None:
            raise KeyError(notification_id)
        current = row["status"]
        if STATUS_RANK[state] <= STATUS_RANK[current]:
            return current
        field = {"read": "read_at", "action_done": "action_done_at"}.get(state)
        if field:
            self.db.execute(f"UPDATE local_notifications SET status=?, {field}=? WHERE id=?", (state, self._now(at).isoformat(), notification_id))
        else:
            self.db.execute("UPDATE local_notifications SET status=? WHERE id=?", (state, notification_id))
        self.db.commit()
        return state

    def register_token(self, device_id: str, user_id: str, token: str, at: datetime | None = None) -> None:
        if not device_id or not user_id or len(token) < 20 or len(token) > 4096 or "\n" in token:
            raise ValueError("Invalid FCM registration")
        self.db.execute(
            """INSERT INTO device_tokens VALUES(?,?,?,?,?)
            ON CONFLICT(device_id) DO UPDATE SET user_id=excluded.user_id,
              fcm_token=excluded.fcm_token, enabled=1, updated_at=excluded.updated_at""",
            (device_id, user_id, token, 1, self._now(at).isoformat()),
        )
        self.db.commit()

    def revoke_token(self, device_id: str, at: datetime | None = None) -> None:
        self.db.execute("UPDATE device_tokens SET fcm_token=NULL, enabled=0, updated_at=? WHERE device_id=?", (self._now(at).isoformat(), device_id))
        self.db.commit()

    def prepared_whatsapp_text(self, text: str) -> str:
        if not text or len(text) > 800 or SENSITIVE_WHATSAPP_TEXT.search(text):
            raise ValueError("WhatsApp message is empty, too long or sensitive")
        return text

    def count(self, user_id: str | None = None) -> int:
        if user_id:
            return int(self.db.execute("SELECT count(*) FROM local_notifications WHERE user_id=?", (user_id,)).fetchone()[0])
        return int(self.db.execute("SELECT count(*) FROM local_notifications").fetchone()[0])
