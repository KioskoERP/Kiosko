"""Executable reference model for Prompt 0.5; stdlib-only, backed by SQLite."""
from __future__ import annotations

import json
import sqlite3
import uuid
from dataclasses import dataclass
from datetime import datetime, timezone
from typing import Any, Iterable

APPS = {"kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"}
FORBIDDEN_KEYS = {"sms", "raw_sms", "sms_body", "pin", "otp", "password", "access_token", "refresh_token", "service_role", "secret"}


def _utc_now() -> str:
    return datetime.now(timezone.utc).isoformat(timespec="milliseconds")


def _reject_sensitive_payload(value: Any, path: str = "payload") -> None:
    if isinstance(value, dict):
        for key, child in value.items():
            if key.lower() in FORBIDDEN_KEYS or any(token in key.lower() for token in ("raw_sms", "otp", "password", "token_secret")):
                raise ValueError(f"forbidden sensitive field: {path}.{key}")
            _reject_sensitive_payload(child, f"{path}.{key}")
    elif isinstance(value, list):
        for i, child in enumerate(value):
            _reject_sensitive_payload(child, f"{path}[{i}]")


@dataclass(frozen=True)
class Operation:
    operation_id: str
    organization_id: str
    outlet_id: str | None
    device_id: str
    app_key: str
    entity_type: str
    entity_id: str
    entity_key: str
    operation_type: str
    payload: dict[str, Any]
    base_server_version: int | None = None
    correction_of: str | None = None
    correction_reason: str | None = None
    immutable: bool = False

    @classmethod
    def create(cls, **kwargs: Any) -> "Operation":
        kwargs.setdefault("operation_id", str(uuid.uuid4()))
        kwargs.setdefault("payload", {})
        return cls(**kwargs)

    def validate(self) -> None:
        if self.app_key not in APPS:
            raise ValueError("unsupported app_key")
        if self.operation_type not in {"insert", "update", "delete", "append_correction"}:
            raise ValueError("unsupported operation_type")
        _reject_sensitive_payload(self.payload)
        if self.operation_type == "append_correction":
            if not self.correction_of or not self.correction_reason or not self.correction_reason.strip():
                raise ValueError("correction requires correction_of and a non-empty reason")
        elif self.correction_of is not None or self.correction_reason is not None:
            raise ValueError("correction fields are only valid for append_correction")


class LocalOutbox:
    def __init__(self, connection: sqlite3.Connection):
        self.db = connection
        self.db.row_factory = sqlite3.Row
        schema_path = __file__.replace("offline_engine.py", "sync_queue.sql")
        with open(schema_path, encoding="utf-8") as schema_file:
            self.db.executescript(schema_file.read())

    def enqueue(self, op: Operation, created_at_device: str | None = None) -> bool:
        op.validate()
        cur = self.db.execute(
            """INSERT OR IGNORE INTO sync_queue
            (operation_id,organization_id,outlet_id,device_id,app_key,entity_type,entity_local_id,
             entity_key,operation_type,payload_json,base_server_version,created_at_device,
             correction_of,correction_reason,status)
            VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?, 'pending')""",
            (op.operation_id, op.organization_id, op.outlet_id, op.device_id, op.app_key,
             op.entity_type, op.entity_id, op.entity_key, op.operation_type,
             json.dumps(op.payload, separators=(",", ":")), op.base_server_version,
             created_at_device or _utc_now(), op.correction_of, op.correction_reason),
        )
        self.db.commit()
        return cur.rowcount == 1

    def claim_batch(self, now: str, lease_until: str, limit: int = 50) -> list[sqlite3.Row]:
        if not 1 <= limit <= 50:
            raise ValueError("batch size must be between 1 and 50")
        with self.db:
            rows = self.db.execute(
                """SELECT * FROM sync_queue
                   WHERE (status IN ('pending','retry') AND (next_attempt_at IS NULL OR next_attempt_at <= ?))
                      OR (status='processing' AND processing_lease_until <= ?)
                   ORDER BY created_at_device, operation_id LIMIT ?""",
                (now, now, limit),
            ).fetchall()
            for row in rows:
                self.db.execute(
                    "UPDATE sync_queue SET status='processing', attempts=attempts+1, processing_lease_until=? WHERE operation_id=?",
                    (lease_until, row["operation_id"]),
                )
        return rows

    def mark_retry(self, operation_id: str, next_attempt_at: str, code: str) -> None:
        with self.db:
            self.db.execute(
                """UPDATE sync_queue SET status='retry',next_attempt_at=?,processing_lease_until=NULL,
                   last_error_code=? WHERE operation_id=? AND status='processing'""",
                (next_attempt_at, code, operation_id),
            )

    def apply_result(self, operation_id: str, result: dict[str, Any]) -> None:
        outcome = result.get("outcome")
        status = {"accepted": "succeeded", "conflict": "conflict", "rejected": "dead_letter"}.get(outcome)
        if status is None:
            raise ValueError("unknown server outcome")
        payload = result.get("server_payload")
        with self.db:
            self.db.execute(
                """UPDATE sync_queue SET status=?,processing_lease_until=NULL,last_error_code=?,
                   server_record_id=?,server_version=?,server_created_at=?,server_payload_json=?,completed_at=?
                   WHERE operation_id=?""",
                (status, result.get("error_code"), result.get("server_record_id"), result.get("server_version"),
                 result.get("server_created_at"), json.dumps(payload, separators=(",", ":")) if payload else None,
                 _utc_now(), operation_id),
            )


class SyncServer:
    """SQLite stand-in for the transactional Postgres RPC used by the Edge Function."""
    def __init__(self, connection: sqlite3.Connection):
        self.db = connection
        self.db.row_factory = sqlite3.Row
        self.db.executescript("""
            PRAGMA foreign_keys=ON;
            CREATE TABLE IF NOT EXISTS receipts (
              organization_id TEXT NOT NULL, device_id TEXT NOT NULL, operation_id TEXT NOT NULL,
              outcome TEXT NOT NULL, response_json TEXT NOT NULL, received_at TEXT NOT NULL,
              PRIMARY KEY (organization_id, device_id, operation_id)
            );
            CREATE TABLE IF NOT EXISTS records (
              id TEXT PRIMARY KEY, organization_id TEXT NOT NULL, outlet_id TEXT,
              outlet_scope TEXT GENERATED ALWAYS AS (coalesce(outlet_id, '__organization__')) STORED,
              app_key TEXT NOT NULL, entity_type TEXT NOT NULL, entity_key TEXT NOT NULL,
              payload_json TEXT NOT NULL, version INTEGER NOT NULL,
              server_created_at TEXT NOT NULL, server_updated_at TEXT NOT NULL,
              immutable INTEGER NOT NULL DEFAULT 0, deleted INTEGER NOT NULL DEFAULT 0,
              correction_of TEXT, correction_reason TEXT,
              UNIQUE (organization_id, app_key, outlet_scope, entity_type, entity_key)
            );
        """)

    def apply(self, op: Operation, server_time: str | None = None) -> dict[str, Any]:
        op.validate()
        now = server_time or _utc_now()
        key = (op.organization_id, op.device_id, op.operation_id)
        with self.db:
            cached = self.db.execute(
                "SELECT response_json FROM receipts WHERE organization_id=? AND device_id=? AND operation_id=?", key
            ).fetchone()
            if cached:
                return json.loads(cached["response_json"])
            result = self._apply_new(op, now)
            self.db.execute(
                "INSERT INTO receipts VALUES (?,?,?,?,?,?)",
                (*key, result["outcome"], json.dumps(result, separators=(",", ":")), now),
            )
            return result

    def _apply_new(self, op: Operation, now: str) -> dict[str, Any]:
        def conflict(row: sqlite3.Row, code: str = "SERVER_RECORD_WINS") -> dict[str, Any]:
            return {"outcome": "conflict", "error_code": code, "server_record_id": row["id"],
                    "server_version": row["version"], "server_created_at": row["server_created_at"],
                    "server_payload": dict(row)}

        existing = self.db.execute(
            """SELECT * FROM records WHERE organization_id=? AND app_key=? AND outlet_scope=?
               AND entity_type=? AND entity_key=?""",
            (op.organization_id, op.app_key, op.outlet_id or "__organization__", op.entity_type, op.entity_key),
        ).fetchone()

        if op.operation_type == "insert":
            if existing:
                return conflict(existing)
            self.db.execute(
                """INSERT INTO records
                   (id,organization_id,outlet_id,app_key,entity_type,entity_key,payload_json,version,
                    server_created_at,server_updated_at,immutable)
                   VALUES (?,?,?,?,?,?,?,1,?,?,?)""",
                (op.entity_id, op.organization_id, op.outlet_id, op.app_key, op.entity_type, op.entity_key,
                 json.dumps(op.payload, separators=(",", ":")), now, now,
                 int(op.immutable or op.entity_type in {"sms_transaction", "sms_import", "sms_ledger_entry"})),
            )
            row = self.db.execute("SELECT * FROM records WHERE id=?", (op.entity_id,)).fetchone()
            return {"outcome": "accepted", "server_record_id": row["id"], "server_version": 1,
                    "server_created_at": now, "server_payload": dict(row)}

        if op.operation_type == "append_correction":
            target = self.db.execute(
                """SELECT * FROM records WHERE id=? AND organization_id=? AND app_key=?
                   AND outlet_id IS ?""",
                (op.correction_of, op.organization_id, op.app_key, op.outlet_id),
            ).fetchone()
            if target is None:
                return {"outcome": "rejected", "error_code": "CORRECTION_TARGET_NOT_FOUND"}
            if not target["immutable"]:
                return {"outcome": "rejected", "error_code": "CORRECTION_TARGET_NOT_IMMUTABLE"}
            self.db.execute(
                """INSERT INTO records
                   (id,organization_id,outlet_id,app_key,entity_type,entity_key,payload_json,version,
                    server_created_at,server_updated_at,correction_of,correction_reason)
                   VALUES (?,?,?,?,?,?,?,?,?,?,?,?)""",
                (op.entity_id, op.organization_id, op.outlet_id, op.app_key, "correction", op.entity_id,
                 json.dumps({"before": json.loads(target["payload_json"]), "after": op.payload}, separators=(",", ":")),
                 1, now, now, op.correction_of, op.correction_reason.strip()),
            )
            row = self.db.execute("SELECT * FROM records WHERE id=?", (op.entity_id,)).fetchone()
            return {"outcome": "accepted", "server_record_id": row["id"], "server_version": 1,
                    "server_created_at": now, "server_payload": dict(row)}

        if existing is None:
            return {"outcome": "rejected", "error_code": "SERVER_RECORD_NOT_FOUND"}
        if existing["immutable"]:
            return {"outcome": "rejected", "error_code": "IMMUTABLE_SOURCE_RECORD"}
        if op.base_server_version != existing["version"]:
            return conflict(existing, "STALE_BASE_VERSION")
        if op.operation_type == "delete":
            self.db.execute("UPDATE records SET deleted=1,version=version+1,server_updated_at=? WHERE id=?", (now, existing["id"]))
        else:
            self.db.execute(
                "UPDATE records SET payload_json=?,version=version+1,server_updated_at=? WHERE id=?",
                (json.dumps(op.payload, separators=(",", ":")), now, existing["id"]),
            )
        row = self.db.execute("SELECT * FROM records WHERE id=?", (existing["id"],)).fetchone()
        return {"outcome": "accepted", "server_record_id": row["id"], "server_version": row["version"],
                "server_created_at": row["server_created_at"], "server_payload": dict(row)}


@dataclass(frozen=True)
class OfflineAccess:
    state: str
    grace_days: int
    days_remaining: int
    connect_before: str | None
    reason: str | None = None


class ServerClockGuard:
    CLOCK_SKEW_MS = 5 * 60 * 1000

    @staticmethod
    def grace_days(tier_code: str) -> int:
        tier = tier_code.strip().lower()
        if tier in {"essentiel", "essential", "pro"}:
            return 7
        if tier in {"réseau", "reseau", "network"}:
            return 14
        raise ValueError(f"unknown subscription tier: {tier_code}")

    @classmethod
    def evaluate(cls, tier_code: str, server_time_ms: int, last_elapsed_ms: int,
                 current_wall_ms: int, current_elapsed_ms: int,
                 last_wall_ms: int | None = None) -> OfflineAccess:
        grace = cls.grace_days(tier_code)
        checkpoint_wall = server_time_ms if last_wall_ms is None else last_wall_ms
        if current_wall_ms < checkpoint_wall - cls.CLOCK_SKEW_MS:
            return OfflineAccess("CLOCK_ROLLBACK", grace, 0, None, "wall clock moved backwards since the last checkpoint")
        if current_elapsed_ms >= last_elapsed_ms:
            expected = server_time_ms + (current_elapsed_ms - last_elapsed_ms)
            if current_wall_ms < expected - cls.CLOCK_SKEW_MS:
                return OfflineAccess("CLOCK_ROLLBACK", grace, 0, None, "wall clock moved backwards during this boot")

        age_ms = max(0, current_wall_ms - server_time_ms)
        day_ms = 24 * 60 * 60 * 1000
        elapsed_days = age_ms // day_ms
        remaining = max(0, grace - int((age_ms + day_ms - 1) // day_ms))
        connect_before_ms = server_time_ms + grace * day_ms
        deadline = datetime.fromtimestamp(connect_before_ms / 1000, tz=timezone.utc).isoformat(timespec="seconds")
        if age_ms > grace * day_ms:
            return OfflineAccess("RESTRICTED_CAPTURE_ONLY", grace, 0, deadline, "offline grace period exceeded")
        if age_ms <= 3 * day_ms:
            return OfflineAccess("ACTIVE_BADGE", grace, remaining, deadline)
        return OfflineAccess("CONNECT_BEFORE_DATE", grace, remaining, deadline)
