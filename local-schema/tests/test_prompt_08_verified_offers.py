"""Static contracts for Prompt 0.8 verified referral/promotion reservations.

These checks are intentionally not a substitute for executing the migrations on PostgreSQL 17.
"""
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SQL = (ROOT / "supabase/migrations/20261102140100_prompt_08_verified_offers.sql").read_text()
BASE = (ROOT / "supabase/migrations/20261102140000_prompt_08_subscriptions_access.sql").read_text()
REPOSITORY = (ROOT / "core/shared/src/main/java/com/naxa/core/subscription/SubscriptionPaymentRepository.kt").read_text()
SCREEN = (ROOT / "core/shared/src/main/java/com/naxa/core/ui/components/SubscriptionPaymentScreen.kt").read_text()
EXPORT = (ROOT / "core/shared/src/main/java/com/naxa/core/offline/LocalDatabaseExport.kt").read_text()


class Prompt08VerifiedOfferTests(unittest.TestCase):
    def test_promo_codes_have_period_scope_caps_and_single_redemption_per_org(self):
        self.assertIn("private.subscription_promo_codes", SQL)
        self.assertIn("active_from", SQL)
        self.assertIn("active_until", SQL)
        self.assertIn("max_redemptions", SQL)
        self.assertIn("minimum_term_months", SQL)
        self.assertIn("UNIQUE (promo_code_id, organization_id)", SQL)
        self.assertIn("promo_code_id=v_promo.id", SQL)

    def test_referral_requires_a_paid_active_subscription_and_distinct_orgs(self):
        self.assertIn("v_sub.status::text <> 'active'", SQL)
        self.assertIn("referrer_organization_id <> referee_organization_id", SQL)
        self.assertIn("v_ref_code.organization_id=v_claim.organization_id", SQL)
        self.assertIn("v_ref_sub.status::text <> 'active'", SQL)
        self.assertIn("UNIQUE (referee_organization_id, app)", SQL)

    def test_both_referral_participants_reserve_annual_gift_budget(self):
        self.assertIn("ARRAY[v_claim.organization_id,v_ref_org]", SQL)
        self.assertIn("ORDER BY organization_id FOR UPDATE", SQL)
        self.assertIn("consumed_months+v_budget.reserved_months+v_add>3", SQL)
        self.assertIn("reserved_months=reserved_months+v_add", SQL)

    def test_offer_is_consumed_only_when_human_payment_review_approves(self):
        review = BASE[BASE.index("CREATE OR REPLACE FUNCTION public.subscription_review_payment_claim"):]
        self.assertIn("IF p_approve THEN", review)
        self.assertIn("SET state='consumed'", review)
        self.assertIn("SET state='released'", review)
        self.assertIn("status='approved'", review)
        self.assertIn("manual_review", review)
        self.assertIn("AFTER UPDATE OF state", SQL)
        self.assertIn("subscription_apply_verified_offer_counterparty", SQL)

    def test_inviter_month_is_awarded_only_after_approved_referral(self):
        trigger = SQL[SQL.index("CREATE OR REPLACE FUNCTION private.subscription_apply_verified_offer_counterparty"):]
        self.assertIn("IF NEW.state='consumed' THEN", trigger)
        self.assertIn("expires_at=GREATEST(expires_at,now())+interval '1 month'", trigger)
        self.assertIn("UPDATE private.subscription_referral_redemptions SET state='consumed'", trigger)
        self.assertIn("UPDATE private.subscription_referral_redemptions SET state='released'", trigger)

    def test_null_purpose_and_invalid_codes_fail_closed(self):
        self.assertIn("p_purpose IS NULL OR p_purpose NOT IN ('welcome','referral','promo')", SQL)
        self.assertIn("Promo code is invalid, inactive, out of period or incompatible", SQL)
        self.assertIn("Referral code is invalid or cannot be used", SQL)
        self.assertIn("Referral and promo reservations require verified", BASE)

    def test_authenticated_rpcs_restrict_promo_issuance_and_offer_reservation(self):
        self.assertIn("r.code='mother_account'", SQL)
        self.assertIn("REVOKE ALL ON FUNCTION public.subscription_create_promo_code", SQL)
        self.assertIn("GRANT EXECUTE ON FUNCTION public.subscription_create_promo_code", SQL)
        self.assertIn("REVOKE ALL ON FUNCTION public.subscription_reserve_verified_offer", SQL)
        self.assertIn("GRANT EXECUTE ON FUNCTION public.subscription_reserve_verified_offer", SQL)

    def test_mobile_orchestration_never_approves_a_claim(self):
        self.assertIn("submitClaimWithVerifiedOffer", REPOSITORY)
        self.assertIn("reserveVerifiedOffer(claim.claimId", REPOSITORY)
        self.assertIn("The claim remains pending for human review", REPOSITORY)
        self.assertIn("onSubmitClaimWithOffer", SCREEN)
        self.assertIn("subscription_manual_review_notice", SCREEN)
        self.assertNotIn("subscription_review_payment_claim", REPOSITORY)

    def test_local_export_uses_file_provider_and_has_no_network_client(self):
        self.assertIn("LocalDatabaseExport.createArchive(context, database)", SCREEN)
        self.assertIn("FileProvider.getUriForFile", EXPORT)
        self.assertIn('ZipEntry("EXPORT_NOTICE.txt")', EXPORT)
        self.assertNotIn("HttpURLConnection", EXPORT)


if __name__ == "__main__":
    unittest.main()
