import os, sqlite3, sys, unittest
from datetime import datetime, timezone
sys.path.insert(0, os.path.abspath(os.path.join(os.path.dirname(__file__), "..")))
from account_provisioning_model import AccountProvisioningModel

class Prompt04ModelTests(unittest.TestCase):
    def setUp(self):
        self.db=sqlite3.connect(":memory:")
        self.model=AccountProvisioningModel(self.db)
        self.plans=[{"app_code":"kiosko","plan_id":"plan-pro","tier_code":"Pro","duration_days":30,"trial_days":7,"discount_percent":10}]
    def tearDown(self):
        self.db.close()
    def provision(self):
        self.model.provision(authorized_admin=True,account_id="u1",phone="+237600000001",name="Client",organization_id="o1",outlet_id="out1",app_plans=self.plans,temporary_password="Temp!123")
    def test_admin_creation_requires_authorized_administrator(self):
        args=dict(account_id="u1",phone="+237600000001",name="Client",organization_id="o1",outlet_id="out1",app_plans=self.plans,temporary_password="Temp!123")
        with self.assertRaises(PermissionError): self.model.provision(authorized_admin=False,**args)
        self.provision()
        self.assertEqual(self.db.execute("SELECT must_change_password FROM accounts WHERE id='u1'").fetchone()[0],1)
    def test_first_password_change_requires_six_characters_and_lifts_gate(self):
        self.provision()
        with self.assertRaises(ValueError): self.model.first_password_change("u1","12345")
        self.model.first_password_change("u1","NewPass123")
        self.assertEqual(self.db.execute("SELECT must_change_password FROM accounts WHERE id='u1'").fetchone()[0],0)
    def test_third_distinct_device_revokes_oldest_and_notifies_owner(self):
        self.provision(); base=datetime(2026,1,1,tzinfo=timezone.utc)
        self.assertIsNone(self.model.register_device("u1","out1","device-001","kiosko",base))
        self.assertIsNone(self.model.register_device("u1","out1","device-002","kiosko",base.replace(day=2)))
        closed=self.model.register_device("u1","out1","device-003","kiosko",base.replace(day=3))
        self.assertEqual(closed,"device-001")
        self.assertEqual(self.db.execute("SELECT count(*) FROM devices WHERE revoked_at IS NULL").fetchone()[0],2)
        self.assertEqual(self.db.execute("SELECT count(*) FROM owner_notifications").fetchone()[0],1)
    def test_five_failed_logins_lock_for_fifteen_minutes(self):
        base=datetime(2026,1,1,tzinfo=timezone.utc)
        for _ in range(4): self.assertIsNone(self.model.record_login_failure("+237600000001",base))
        locked=self.model.record_login_failure("+237600000001",base)
        self.assertEqual((locked-base).total_seconds(),900)
        self.assertEqual(self.model.record_login_failure("+237600000001",base.replace(minute=10)),locked)
    def test_only_supported_applications_are_allowed(self):
        invalid=[{"app_code":"other","plan_id":"p","tier_code":"Pro","duration_days":30}]
        args=dict(authorized_admin=True,account_id="u1",phone="+237600000001",name="Client",organization_id="o1",outlet_id="out1",app_plans=invalid,temporary_password="Temp!123")
        with self.assertRaises(ValueError): self.model.provision(**args)

if __name__=="__main__": unittest.main(verbosity=2)
