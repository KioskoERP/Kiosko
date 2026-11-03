"""SQLite reference model for Prompt 0.4 account/device acceptance scenarios.

This is a deterministic local test model, not an Auth/SQL integration emulator.
"""
from __future__ import annotations
import hashlib
import os
import sqlite3
from datetime import datetime, timedelta, timezone
from typing import Optional

APPS = {"kiosko", "bootik", "zipple", "naxa_services", "cotiz", "loyable", "naxa_hotel"}

def now_utc() -> datetime:
    return datetime.now(timezone.utc)

class AccountProvisioningModel:
    def __init__(self, db: sqlite3.Connection):
        self.db=db
        self.db.row_factory=sqlite3.Row
        self.db.executescript("""
        PRAGMA foreign_keys=ON;
        CREATE TABLE IF NOT EXISTS accounts(
          id TEXT PRIMARY KEY, phone TEXT UNIQUE NOT NULL, email TEXT, name TEXT NOT NULL,
          organization_id TEXT NOT NULL, outlet_id TEXT, must_change_password INTEGER NOT NULL DEFAULT 1,
          password_salt BLOB NOT NULL, password_hash BLOB NOT NULL, status TEXT NOT NULL DEFAULT 'active'
        );
        CREATE TABLE IF NOT EXISTS account_apps(
          account_id TEXT NOT NULL REFERENCES accounts(id), app_code TEXT NOT NULL,
          plan_id TEXT NOT NULL, tier_code TEXT NOT NULL, duration_days INTEGER NOT NULL,
          trial_days INTEGER NOT NULL, discount_percent REAL NOT NULL,
          PRIMARY KEY(account_id,app_code)
        );
        CREATE TABLE IF NOT EXISTS devices(
          id INTEGER PRIMARY KEY AUTOINCREMENT, account_id TEXT NOT NULL, outlet_id TEXT,
          device_id TEXT NOT NULL, app_code TEXT NOT NULL, created_at TEXT NOT NULL,
          revoked_at TEXT, revoke_reason TEXT
        );
        CREATE TABLE IF NOT EXISTS owner_notifications(
          id INTEGER PRIMARY KEY AUTOINCREMENT, outlet_id TEXT, closed_device TEXT NOT NULL,
          created_at TEXT NOT NULL
        );
        CREATE TABLE IF NOT EXISTS login_locks(
          phone TEXT PRIMARY KEY, failures INTEGER NOT NULL, locked_until TEXT
        );
        """)

    @staticmethod
    def _hash(password: str, salt: bytes) -> bytes:
        return hashlib.pbkdf2_hmac("sha256", password.encode(), salt, 150_000)

    def provision(self, *, authorized_admin: bool, account_id: str, phone: str, name: str,
                  organization_id: str, outlet_id: str, app_plans: list[dict],
                  temporary_password: str, email: Optional[str]=None) -> None:
        if not authorized_admin:
            raise PermissionError("provisioning is administrator-only")
        if not phone.startswith("+") or len(phone)<9 or not name.strip():
            raise ValueError("invalid identity")
        if len(temporary_password)<6:
            raise ValueError("temporary password too short")
        if not app_plans or any(x.get("app_code") not in APPS for x in app_plans):
            raise ValueError("invalid app plan list")
        if len({x["app_code"] for x in app_plans}) != len(app_plans):
            raise ValueError("duplicate application")
        salt=os.urandom(16)
        with self.db:
            self.db.execute("INSERT INTO accounts(id,phone,email,name,organization_id,outlet_id,must_change_password,password_salt,password_hash) VALUES(?,?,?,?,?,?,1,?,?)",
                (account_id,phone,email,name,organization_id,outlet_id,salt,self._hash(temporary_password,salt)))
            for item in app_plans:
                if item["tier_code"].lower() not in {"essentiel","essential","pro","réseau","reseau","network"}:
                    raise ValueError("unknown offline grace tier")
                if int(item["duration_days"])<1 or not 0<=int(item.get("trial_days",0))<=90 or not 0<=float(item.get("discount_percent",0))<=100:
                    raise ValueError("invalid plan terms")
                self.db.execute("INSERT INTO account_apps VALUES(?,?,?,?,?,?,?)",(
                    account_id,item["app_code"],item["plan_id"],item["tier_code"],int(item["duration_days"]),int(item.get("trial_days",0)),float(item.get("discount_percent",0))))

    def first_password_change(self, account_id: str, new_password: str) -> None:
        if len(new_password)<6: raise ValueError("password must contain at least six characters")
        row=self.db.execute("SELECT password_salt FROM accounts WHERE id=?",(account_id,)).fetchone()
        if row is None: raise LookupError("account not found")
        salt=os.urandom(16)
        with self.db:
            self.db.execute("UPDATE accounts SET password_salt=?,password_hash=?,must_change_password=0 WHERE id=?",
                (salt,self._hash(new_password,salt),account_id))

    def register_device(self, account_id: str, outlet_id: str, device_id: str, app_code: str, at: Optional[datetime]=None) -> Optional[str]:
        if app_code not in APPS: raise ValueError("unknown app")
        at=at or now_utc(); stamp=at.isoformat()
        with self.db:
            existing=self.db.execute("SELECT id FROM devices WHERE account_id=? AND outlet_id IS ? AND device_id=? AND app_code=? AND revoked_at IS NULL",(account_id,outlet_id,device_id,app_code)).fetchone()
            if existing:
                return None
            active=self.db.execute("SELECT device_id,MIN(created_at) created_at FROM devices WHERE outlet_id IS ? AND revoked_at IS NULL GROUP BY device_id ORDER BY created_at,device_id",(outlet_id,)).fetchall()
            closed=None
            active_ids={r["device_id"] for r in active}
            if len(active_ids)>=2 and device_id not in active_ids:
                closed=active[0]["device_id"]
                self.db.execute("UPDATE devices SET revoked_at=?,revoke_reason='DEVICE_LIMIT_OLDEST_REVOKED' WHERE outlet_id IS ? AND device_id=? AND revoked_at IS NULL",(stamp,outlet_id,closed))
                self.db.execute("INSERT INTO owner_notifications(outlet_id,closed_device,created_at) VALUES(?,?,?)",(outlet_id,closed,stamp))
            self.db.execute("INSERT INTO devices(account_id,outlet_id,device_id,app_code,created_at) VALUES(?,?,?,?,?)",(account_id,outlet_id,device_id,app_code,stamp))
            return closed

    def record_login_failure(self, phone: str, at: Optional[datetime]=None) -> Optional[datetime]:
        at=at or now_utc()
        row=self.db.execute("SELECT failures,locked_until FROM login_locks WHERE phone=?",(phone,)).fetchone()
        if row and row["locked_until"] and datetime.fromisoformat(row["locked_until"])>at:
            return datetime.fromisoformat(row["locked_until"])
        failures=1 if row is None or (row["locked_until"] and datetime.fromisoformat(row["locked_until"])<=at) else row["failures"]+1
        locked=at+timedelta(minutes=15) if failures>=5 else None
        with self.db:
            self.db.execute("INSERT INTO login_locks(phone,failures,locked_until) VALUES(?,?,?) ON CONFLICT(phone) DO UPDATE SET failures=excluded.failures,locked_until=excluded.locked_until",(phone,failures,locked.isoformat() if locked else None))
        return locked
