"""Pure subscription pricing and access policy used by the local test suite."""
from __future__ import annotations
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from enum import Enum
from math import ceil
from typing import Optional

DAY = timedelta(days=1)

class SubscriptionState(str, Enum):
    PENDING = "pending"
    TRIALING = "trialing"
    ACTIVE = "active"
    PAST_DUE = "past_due"
    EXPIRED = "expired"
    CANCELLED = "cancelled"
    SUSPENDED = "suspended"

class AccessState(str, Enum):
    NOT_STARTED = "not_started"
    ACTIVE = "active"
    GRACE_PERIOD = "grace_period"
    PROVISIONAL_ACCESS = "provisional_access"
    PAYMENT_BLOCKED = "payment_blocked"
    SUSPENDED = "suspended"
    CLOCK_ROLLBACK = "clock_rollback"

@dataclass(frozen=True)
class SubscriptionSnapshot:
    status: SubscriptionState
    starts_at: datetime
    expires_at: datetime
    grace_days: int
    capture_limit_days: int = 60
    provisional_access_until: Optional[datetime] = None

@dataclass(frozen=True)
class AccessDecision:
    state: AccessState
    can_use_dashboard: bool
    can_sync: bool
    can_notify: bool
    can_capture_locally: bool
    grace_deadline: datetime
    capture_deadline: datetime


def _aware(value: datetime) -> datetime:
    if value.tzinfo is None:
        raise ValueError("All subscription timestamps must be timezone-aware")
    return value.astimezone(timezone.utc)


def evaluate_access(snapshot: SubscriptionSnapshot, now: datetime,
                    last_observed_wall: Optional[datetime] = None) -> AccessDecision:
    now = _aware(now)
    starts = _aware(snapshot.starts_at)
    expires = _aware(snapshot.expires_at)
    if snapshot.grace_days < 0 or snapshot.grace_days > 90:
        raise ValueError("grace_days must be between 0 and 90")
    if snapshot.capture_limit_days < 0 or snapshot.capture_limit_days > 60:
        raise ValueError("capture_limit_days must be between 0 and 60")
    grace_deadline = expires + snapshot.grace_days * DAY
    capture_deadline = expires + snapshot.capture_limit_days * DAY
    capture = (snapshot.status in (SubscriptionState.ACTIVE, SubscriptionState.TRIALING, SubscriptionState.PAST_DUE, SubscriptionState.EXPIRED)
               and now >= starts and now <= capture_deadline)
    if last_observed_wall is not None and now < _aware(last_observed_wall) - timedelta(minutes=5):
        state = AccessState.CLOCK_ROLLBACK
    elif snapshot.status in (SubscriptionState.SUSPENDED, SubscriptionState.CANCELLED, SubscriptionState.PENDING):
        state = AccessState.SUSPENDED if snapshot.status == SubscriptionState.SUSPENDED else AccessState.PAYMENT_BLOCKED
    elif now < starts:
        state = AccessState.NOT_STARTED
    elif now <= expires and snapshot.status in (SubscriptionState.ACTIVE, SubscriptionState.TRIALING, SubscriptionState.PAST_DUE, SubscriptionState.EXPIRED):
        state = AccessState.ACTIVE
    elif now <= grace_deadline and snapshot.status in (SubscriptionState.ACTIVE, SubscriptionState.TRIALING, SubscriptionState.PAST_DUE, SubscriptionState.EXPIRED):
        state = AccessState.GRACE_PERIOD
    elif snapshot.provisional_access_until is not None and now <= _aware(snapshot.provisional_access_until) and snapshot.status in (SubscriptionState.ACTIVE, SubscriptionState.TRIALING, SubscriptionState.PAST_DUE, SubscriptionState.EXPIRED):
        state = AccessState.PROVISIONAL_ACCESS
    else:
        state = AccessState.PAYMENT_BLOCKED
    allowed = state in (AccessState.ACTIVE, AccessState.GRACE_PERIOD, AccessState.PROVISIONAL_ACCESS)
    if state == AccessState.CLOCK_ROLLBACK:
        capture = False
    return AccessDecision(state, allowed, allowed, allowed, capture, grace_deadline, capture_deadline)


def _floor_hundred(value: int) -> int:
    return (value // 100) * 100


def plan_price_xaf(monthly_price_xaf: int, months: int) -> int:
    if monthly_price_xaf <= 0:
        raise ValueError("monthly price must be positive")
    if months == 1:
        return monthly_price_xaf
    if months == 3:
        # Apply the 10% discount, then round the final amount down to the next 100 XAF.
        return _floor_hundred((monthly_price_xaf * 3 * 90) // 100)
    if months == 6:
        return monthly_price_xaf * 5
    if months == 12:
        return monthly_price_xaf * 10
    raise ValueError("Only 1, 3, 6 or 12-month plans are supported")


def upgrade_prorata_xaf(old_monthly_xaf: int, new_monthly_xaf: int, days_remaining: int) -> int:
    if old_monthly_xaf < 0 or new_monthly_xaf <= old_monthly_xaf:
        raise ValueError("An upgrade requires a higher target monthly price")
    if not 0 <= days_remaining <= 366:
        raise ValueError("days_remaining must be in 0..366")
    difference = new_monthly_xaf - old_monthly_xaf
    raw = difference * days_remaining
    return max(100, (raw + 29) // 30) if days_remaining else 100


def welcome_gift_months(paid_at: datetime, period_ended_at: datetime) -> int:
    paid_at, period_ended_at = _aware(paid_at), _aware(period_ended_at)
    return 1 if period_ended_at <= paid_at <= period_ended_at + timedelta(hours=48) else 0

@dataclass
class GiftBudget:
    year: int
    consumed_months: int = 0
    reserved_months: int = 0
    def reserve(self, months: int) -> bool:
        if months <= 0:
            raise ValueError("months must be positive")
        if self.consumed_months + self.reserved_months + months > 3:
            return False
        self.reserved_months += months
        return True
    def consume(self, months: int) -> None:
        if months <= 0 or months > self.reserved_months:
            raise ValueError("Cannot consume an unreserved gift")
        self.reserved_months -= months
        self.consumed_months += months
    def release(self, months: int) -> None:
        if months <= 0 or months > self.reserved_months:
            raise ValueError("Cannot release an unreserved gift")
        self.reserved_months -= months
