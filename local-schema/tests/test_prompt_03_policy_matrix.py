"""Reference authorization matrix tests for Kiosko Prompt 0.3.

These tests exercise the policy model. The PostgreSQL RLS integration suite is
supabase/tests/2026110113_prompt_03_rls_scenarios.sql.
"""
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
import unittest

PARENT = {"owner", "mother_account", "org_admin"}
READ_OUTLET = {"manager", "operator", "viewer"}
WRITE_OUTLET = {"manager", "operator"}
BLOCKED_TRANSACTION = {"platform_admin", "sales_rep", "partner"}


@dataclass
class User:
    roles: set[str] = field(default_factory=set)
    org_roles: dict[str, set[str]] = field(default_factory=dict)
    outlet_roles: dict[tuple[str, str], set[str]] = field(default_factory=dict)
    user_editable_metadata: dict = field(default_factory=dict)


@dataclass
class Subscription:
    org: str
    app: str
    outlet: str | None
    status: str
    starts_at: datetime
    expires_at: datetime | None
    grace_days: int = 0
    plan_active: bool = True
    deleted: bool = False


def has_parent_scope(user: User, org: str) -> bool:
    return bool(user.org_roles.get(org, set()) & PARENT)


def can_read_outlet(user: User, org: str, outlet: str, outlet_org: str) -> bool:
    if org != outlet_org:
        return False
    if has_parent_scope(user, org):
        return True
    return bool(user.outlet_roles.get((org, outlet), set()) & READ_OUTLET)


def can_write_outlet(user: User, org: str, outlet: str, outlet_org: str) -> bool:
    if org != outlet_org:
        return False
    if has_parent_scope(user, org):
        return True
    return bool(user.outlet_roles.get((org, outlet), set()) & WRITE_OUTLET)


def subscription_is_valid(sub: Subscription, now: datetime) -> bool:
    if sub.deleted or not sub.plan_active or sub.starts_at > now:
        return False
    if sub.status in {"cancelled", "suspended", "expired"}:
        return False
    if sub.status not in {"active", "trialing", "past_due"}:
        return False
    if sub.expires_at is None:
        return sub.status in {"active", "trialing"}
    return sub.expires_at + timedelta(days=sub.grace_days) >= now


def subscription_matches_scope(sub: Subscription, org: str, app: str, outlet: str) -> bool:
    return sub.org == org and sub.app == app and (sub.outlet is None or sub.outlet == outlet)


def can_read_transactions(user: User, org: str, app: str, outlet: str,
                          outlet_org: str, subs: list[Subscription], now: datetime) -> bool:
    if user.roles & BLOCKED_TRANSACTION:
        return False
    if not can_read_outlet(user, org, outlet, outlet_org):
        return False
    return any(subscription_matches_scope(s, org, app, outlet) and subscription_is_valid(s, now) for s in subs)


def can_write_transactions(user: User, org: str, app: str, outlet: str,
                           outlet_org: str, subs: list[Subscription], now: datetime) -> bool:
    if user.roles & BLOCKED_TRANSACTION:
        return False
    if not can_write_outlet(user, org, outlet, outlet_org):
        return False
    return any(subscription_matches_scope(s, org, app, outlet) and subscription_is_valid(s, now) for s in subs)


def can_view_user(manager: User, target: User, org: str, outlet: str) -> bool:
    if has_parent_scope(manager, org):
        return True
    if not (manager.outlet_roles.get((org, outlet), set()) & {"manager"}):
        return False
    if (
        target.roles & PARENT
        or target.roles & {"platform_admin"}
        or target.org_roles.get(org, set()) & PARENT
    ):
        return False
    return bool(target.outlet_roles.get((org, outlet), set()))


def can_open_payment_screen(user: User, sub: Subscription, now: datetime) -> bool:
    if user.roles & {"sales_rep", "partner"}:
        return False
    if sub.deleted or sub.status in {"cancelled", "suspended"}:
        return False
    if sub.starts_at > now:
        return False
    if sub.outlet is None:
        return has_parent_scope(user, sub.org)
    return has_parent_scope(user, sub.org) or bool(
        user.outlet_roles.get((sub.org, sub.outlet), set()) & {"manager"}
    )


class Prompt03PolicyMatrixTests(unittest.TestCase):
    def setUp(self):
        self.now = datetime(2026, 11, 2, 12, 0, tzinfo=timezone.utc)
        self.sub_a1 = Subscription("org-a", "kiosko", "outlet-a1", "active",
                                   self.now - timedelta(days=2), self.now + timedelta(days=30))
        self.sub_a2 = Subscription("org-a", "kiosko", "outlet-a2", "active",
                                   self.now - timedelta(days=2), self.now + timedelta(days=30))

    def test_mother_account_sees_all_own_outlets_but_not_other_tenant(self):
        owner = User(org_roles={"org-a": {"mother_account"}})
        self.assertTrue(can_read_outlet(owner, "org-a", "outlet-a1", "org-a"))
        self.assertTrue(can_read_outlet(owner, "org-a", "outlet-a2", "org-a"))
        self.assertFalse(can_read_outlet(owner, "org-b", "outlet-b1", "org-b"))

    def test_manager_sees_only_explicitly_assigned_outlet(self):
        manager = User(outlet_roles={("org-a", "outlet-a1"): {"manager"}})
        self.assertTrue(can_read_transactions(manager, "org-a", "kiosko", "outlet-a1", "org-a", [self.sub_a1], self.now))
        self.assertFalse(can_read_transactions(manager, "org-a", "kiosko", "outlet-a2", "org-a", [self.sub_a2], self.now))

    def test_manager_never_sees_another_owner(self):
        manager = User(outlet_roles={("org-a", "outlet-a1"): {"manager"}})
        owner = User(org_roles={"org-a": {"owner"}}, outlet_roles={("org-a", "outlet-a1"): {"manager"}})
        self.assertFalse(can_view_user(manager, owner, "org-a", "outlet-a1"))

    def test_platform_admin_is_limited_to_subscription_aggregate_path(self):
        admin = User(roles={"platform_admin"})
        self.assertFalse(can_read_transactions(admin, "org-a", "kiosko", "outlet-a1", "org-a", [self.sub_a1], self.now))
        self.assertFalse(can_write_transactions(admin, "org-a", "kiosko", "outlet-a1", "org-a", [self.sub_a1], self.now))

    def test_sales_rep_has_no_transaction_access_even_with_outlet_role(self):
        rep = User(roles={"sales_rep"}, outlet_roles={("org-a", "outlet-a1"): {"manager"}})
        self.assertFalse(can_read_transactions(rep, "org-a", "kiosko", "outlet-a1", "org-a", [self.sub_a1], self.now))

    def test_partner_has_no_transaction_access_even_with_outlet_role(self):
        partner = User(roles={"partner"}, outlet_roles={("org-a", "outlet-a1"): {"manager"}})
        self.assertFalse(can_read_transactions(partner, "org-a", "kiosko", "outlet-a1", "org-a", [self.sub_a1], self.now))

    def test_past_due_two_days_with_seven_days_grace_remains_accessible(self):
        sub = Subscription("org-a", "kiosko", "outlet-a1", "past_due",
                           self.now - timedelta(days=60), self.now - timedelta(days=2), grace_days=7)
        manager = User(outlet_roles={("org-a", "outlet-a1"): {"manager"}})
        self.assertTrue(subscription_is_valid(sub, self.now))
        self.assertTrue(can_read_transactions(manager, "org-a", "kiosko", "outlet-a1", "org-a", [sub], self.now))

    def test_past_due_ten_days_with_three_days_grace_denies_read_and_write(self):
        sub = Subscription("org-a", "kiosko", "outlet-a1", "past_due",
                           self.now - timedelta(days=60), self.now - timedelta(days=10), grace_days=3)
        manager = User(outlet_roles={("org-a", "outlet-a1"): {"manager"}})
        self.assertFalse(can_read_transactions(manager, "org-a", "kiosko", "outlet-a1", "org-a", [sub], self.now))
        self.assertFalse(can_write_transactions(manager, "org-a", "kiosko", "outlet-a1", "org-a", [sub], self.now))

    def test_expired_subscription_keeps_payment_screen_and_acknowledgement_path(self):
        sub = Subscription("org-a", "kiosko", "outlet-a1", "past_due",
                           self.now - timedelta(days=60), self.now - timedelta(days=10), grace_days=3)
        manager = User(outlet_roles={("org-a", "outlet-a1"): {"manager"}})
        self.assertTrue(can_open_payment_screen(manager, sub, self.now))
        self.assertFalse(subscription_is_valid(sub, self.now))

    def test_only_parent_or_assigned_manager_can_open_payment_screen(self):
        sub = Subscription("org-a", "kiosko", "outlet-a1", "active",
                           self.now - timedelta(days=2), self.now + timedelta(days=10))
        manager = User(outlet_roles={("org-a", "outlet-a1"): {"manager"}})
        operator = User(outlet_roles={("org-a", "outlet-a1"): {"operator"}})
        viewer = User(outlet_roles={("org-a", "outlet-a1"): {"viewer"}})
        self.assertTrue(can_open_payment_screen(manager, sub, self.now))
        self.assertFalse(can_open_payment_screen(operator, sub, self.now))
        self.assertFalse(can_open_payment_screen(viewer, sub, self.now))

    def test_cancelled_or_suspended_subscription_cannot_open_payment_screen(self):
        owner = User(org_roles={"org-a": {"owner"}})
        for status in ("cancelled", "suspended"):
            with self.subTest(status=status):
                sub = Subscription("org-a", "kiosko", None, status,
                                   self.now - timedelta(days=2), self.now - timedelta(days=1))
                self.assertFalse(can_open_payment_screen(owner, sub, self.now))

    def test_viewer_can_read_but_cannot_write(self):
        viewer = User(outlet_roles={("org-a", "outlet-a1"): {"viewer"}})
        self.assertTrue(can_read_transactions(viewer, "org-a", "kiosko", "outlet-a1", "org-a", [self.sub_a1], self.now))
        self.assertFalse(can_write_transactions(viewer, "org-a", "kiosko", "outlet-a1", "org-a", [self.sub_a1], self.now))

    def test_operator_can_write_only_in_assigned_outlet(self):
        operator = User(outlet_roles={("org-a", "outlet-a1"): {"operator"}})
        self.assertTrue(can_write_transactions(operator, "org-a", "kiosko", "outlet-a1", "org-a", [self.sub_a1], self.now))
        self.assertFalse(can_write_transactions(operator, "org-a", "kiosko", "outlet-a2", "org-a", [self.sub_a2], self.now))

    def test_admin_and_sales_roles_do_not_come_from_user_editable_metadata(self):
        user = User(org_roles={"org-a": {"mother_account"}}, user_editable_metadata={"role": "platform_admin"})
        self.assertFalse(user.roles & {"platform_admin"})
        self.assertTrue(can_read_transactions(user, "org-a", "kiosko", "outlet-a1", "org-a", [self.sub_a1], self.now))

    def test_plan_or_subscription_soft_delete_invalidates_access(self):
        deleted_sub = Subscription("org-a", "kiosko", "outlet-a1", "active",
                                   self.now - timedelta(days=2), self.now + timedelta(days=30), deleted=True)
        inactive_plan = Subscription("org-a", "kiosko", "outlet-a1", "active",
                                      self.now - timedelta(days=2), self.now + timedelta(days=30), plan_active=False)
        self.assertFalse(subscription_is_valid(deleted_sub, self.now))
        self.assertFalse(subscription_is_valid(inactive_plan, self.now))


if __name__ == "__main__":
    unittest.main()
