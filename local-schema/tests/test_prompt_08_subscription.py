import unittest
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from datetime import datetime, timedelta, timezone
from subscription_engine import (
    AccessState, GiftBudget, SubscriptionSnapshot, SubscriptionState,
    evaluate_access, plan_price_xaf, upgrade_prorata_xaf, welcome_gift_months,
)
UTC = timezone.utc
BASE = datetime(2026, 11, 1, 12, 0, tzinfo=UTC)

class SubscriptionPricingTests(unittest.TestCase):
    def test_three_month_discount_rounds_down_to_hundred(self):
        self.assertEqual(plan_price_xaf(1000, 3), 2700)
        self.assertEqual(plan_price_xaf(1500, 3), 4000)
    def test_six_and_twelve_month_bundles(self):
        self.assertEqual(plan_price_xaf(1000, 6), 5000)
        self.assertEqual(plan_price_xaf(1000, 12), 10000)
    def test_upgrade_example_exact(self):
        self.assertEqual(upgrade_prorata_xaf(1000, 3000, 15), 1000)
    def test_upgrade_rounds_up_without_undercharging(self):
        self.assertEqual(upgrade_prorata_xaf(1000, 3000, 1), 100)
    def test_upgrade_minimum_is_one_hundred(self):
        self.assertEqual(upgrade_prorata_xaf(1000, 1001, 1), 100)
    def test_invalid_plans_and_downgrades_rejected(self):
        with self.assertRaises(ValueError): plan_price_xaf(1000, 2)
        with self.assertRaises(ValueError): upgrade_prorata_xaf(3000, 1000, 15)
    def test_welcome_window_48_hours_inclusive(self):
        self.assertEqual(welcome_gift_months(BASE + timedelta(hours=48), BASE), 1)
        self.assertEqual(welcome_gift_months(BASE + timedelta(hours=48, seconds=1), BASE), 0)
        self.assertEqual(welcome_gift_months(BASE - timedelta(seconds=1), BASE), 0)
    def test_gift_budget_reserves_atomically_and_consumes(self):
        budget = GiftBudget(2026)
        self.assertTrue(budget.reserve(2))
        self.assertFalse(budget.reserve(2))
        budget.consume(1)
        self.assertEqual((budget.consumed_months, budget.reserved_months), (1, 1))
        budget.release(1)
        self.assertEqual((budget.consumed_months, budget.reserved_months), (1, 0))

class SubscriptionAccessTests(unittest.TestCase):
    def snapshot(self, **kw):
        values = dict(status=SubscriptionState.ACTIVE, starts_at=BASE,
                      expires_at=BASE + timedelta(days=30), grace_days=7)
        values.update(kw)
        return SubscriptionSnapshot(**values)
    def test_active_until_exact_expiry(self):
        exp = BASE + timedelta(days=30)
        self.assertEqual(evaluate_access(self.snapshot(), exp).state, AccessState.ACTIVE)
    def test_grace_starts_after_expiry_and_matches_configured_days(self):
        exp = BASE + timedelta(days=30)
        d = evaluate_access(self.snapshot(), exp + timedelta(seconds=1))
        self.assertEqual(d.state, AccessState.GRACE_PERIOD)
        self.assertTrue(d.can_sync and d.can_notify)
        self.assertEqual(d.grace_deadline, exp + timedelta(days=7))
    def test_grace_deadline_inclusive_as_server_predicate(self):
        exp = BASE + timedelta(days=30)
        self.assertEqual(evaluate_access(self.snapshot(), exp + timedelta(days=7)).state, AccessState.GRACE_PERIOD)
        self.assertEqual(evaluate_access(self.snapshot(), exp + timedelta(days=7, microseconds=1)).state, AccessState.PAYMENT_BLOCKED)
    def test_not_started(self):
        snap = self.snapshot(starts_at=BASE + timedelta(days=2))
        self.assertEqual(evaluate_access(snap, BASE).state, AccessState.NOT_STARTED)
    def test_suspended_never_uses_grace(self):
        snap = self.snapshot(status=SubscriptionState.SUSPENDED)
        d = evaluate_access(snap, BASE + timedelta(days=31))
        self.assertEqual(d.state, AccessState.SUSPENDED)
        self.assertFalse(d.can_sync)
    def test_expired_beyond_grace_blocks_sync_but_keeps_capture_window(self):
        exp = BASE + timedelta(days=30)
        d = evaluate_access(self.snapshot(), exp + timedelta(days=8))
        self.assertFalse(d.can_use_dashboard or d.can_sync or d.can_notify)
        self.assertTrue(d.can_capture_locally)
    def test_local_capture_stops_after_60_days_without_deleting_data(self):
        exp = BASE + timedelta(days=30)
        self.assertTrue(evaluate_access(self.snapshot(), exp + timedelta(days=60)).can_capture_locally)
        self.assertFalse(evaluate_access(self.snapshot(), exp + timedelta(days=60, microseconds=1)).can_capture_locally)
    def test_expired_status_remains_allowed_only_during_configured_grace(self):
        exp = BASE + timedelta(days=30)
        snap = self.snapshot(status=SubscriptionState.EXPIRED, grace_days=7)
        self.assertEqual(evaluate_access(snap, exp + timedelta(days=1)).state, AccessState.GRACE_PERIOD)
        self.assertEqual(evaluate_access(snap, exp + timedelta(days=8)).state, AccessState.PAYMENT_BLOCKED)

    def test_one_time_provisional_access_is_honored_until_inclusive_deadline(self):
        exp = BASE + timedelta(days=30)
        provisional_until = exp + timedelta(days=8)
        snap = self.snapshot(provisional_access_until=provisional_until)
        allowed = evaluate_access(snap, provisional_until)
        self.assertEqual(allowed.state, AccessState.PROVISIONAL_ACCESS)
        self.assertTrue(allowed.can_use_dashboard and allowed.can_sync and allowed.can_notify)
        denied = evaluate_access(snap, provisional_until + timedelta(microseconds=1))
        self.assertEqual(denied.state, AccessState.PAYMENT_BLOCKED)

    def test_capture_is_not_allowed_before_subscription_starts_or_when_cancelled(self):
        not_started = self.snapshot(starts_at=BASE + timedelta(days=1))
        self.assertFalse(evaluate_access(not_started, BASE).can_capture_locally)
        cancelled = self.snapshot(status=SubscriptionState.CANCELLED)
        self.assertFalse(evaluate_access(cancelled, BASE + timedelta(days=1)).can_capture_locally)

    def test_clock_rollback_fails_closed(self):
        d = evaluate_access(self.snapshot(), BASE, last_observed_wall=BASE + timedelta(hours=1))
        self.assertEqual(d.state, AccessState.CLOCK_ROLLBACK)
        self.assertFalse(d.can_sync or d.can_capture_locally)
    def test_grace_is_data_driven_not_plan_tier(self):
        snap = self.snapshot(grace_days=14)
        exp = snap.expires_at
        self.assertEqual(evaluate_access(snap, exp + timedelta(days=10)).state, AccessState.GRACE_PERIOD)
        self.assertEqual(evaluate_access(snap, exp + timedelta(days=15)).state, AccessState.PAYMENT_BLOCKED)

if __name__ == '__main__': unittest.main(verbosity=2)
