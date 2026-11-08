from __future__ import annotations

import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def read(path: str) -> str:
    return (ROOT / path).read_text(encoding="utf-8")


class KioskoPrompt12AccountingReviewTests(unittest.TestCase):
    def test_activation_queue_keeps_events_without_provider_transaction_id(self):
        dao = read("core/shared/src/main/java/com/naxa/core/accounting/KioskoAccountingDao.kt")
        method = dao.index("fun pendingActivationTransactions(")
        start = dao.rfind("@Query(", 0, method)
        end = dao.index("@Query(", method)
        query = dao[start:end]
        self.assertIn("record_status='PENDING_ACTIVATION'", query)
        self.assertNotIn("transaction_id IS NOT NULL", query)

    def test_cutoff_is_checked_before_structured_transaction_fields(self):
        repository = read("core/shared/src/main/java/com/naxa/core/offline/KioskoSmsAccountingRepository.kt")
        start = repository.index("private suspend fun finalizePendingTransaction(")
        end = repository.index("private fun balancesFor(", start)
        code = repository[start:end]
        self.assertIn("KioskoSmsActivationPolicy.decide(", code)
        self.assertIn("transaction.transactionId != null", code)
        self.assertLess(code.index("KioskoSmsActivationPolicy.decide("), code.index("val parsed = parsedFrom(transaction)"))

        policy = read("core/shared/src/main/java/com/naxa/core/offline/KioskoSmsActivationPolicy.kt")
        self.assertIn("transactionAtEpochMs <= 0L || accountingStartedAtEpochMs <= 0L", policy)
        self.assertIn("KioskoSmsActivationDecision.HISTORICAL", policy)
        self.assertIn("KioskoSmsActivationDecision.NEEDS_REVIEW", policy)

    def test_mtn_merchant_payment_never_enters_orangemoney_finalizer(self):
        repository = read("core/shared/src/main/java/com/naxa/core/offline/KioskoSmsAccountingRepository.kt")
        policy = read("core/shared/src/main/java/com/naxa/core/offline/KioskoMtnFinalizationPolicy.kt")
        tests = read("core/shared/src/test/java/com/naxa/core/offline/KioskoMtnFinalizationPolicyTest.kt")
        start = repository.index("private suspend fun finalizePendingTransaction(")
        end = repository.index("private suspend fun finalizeMtnPendingTransaction(", start)
        dispatch = repository[start:end]
        self.assertIn('transaction.providerCode == "mtn_mobile_money"', dispatch)
        self.assertIn("finalizeMtnPendingTransaction(opening, transaction)", dispatch)
        self.assertIn("MERCHANT_LEDGER_NOT_READY", policy)
        self.assertIn("confirmedMerchantPaymentStaysReviewOnlyUntilMtnFloatLedgerExists", tests)
        self.assertIn("MERCHANT_IDENTITY_UNCONFIRMED", policy)

    def test_non_posted_sms_are_queryable_and_shown_in_the_app(self):
        dao = read("core/shared/src/main/java/com/naxa/core/accounting/KioskoAccountingDao.kt")
        repository = read("core/shared/src/main/java/com/naxa/core/offline/KioskoSmsAccountingRepository.kt")
        screen = read("core/shared/src/main/java/com/naxa/core/sms/KioskoSmsAccountingSetupSection.kt")
        self.assertIn("fun reviewQueue(", dao)
        self.assertIn("'PENDING_ACTIVATION','PENDING_CLASSIFICATION','NEEDS_REVIEW'", dao)
        self.assertIn("suspend fun reviewQueue(", repository)
        self.assertIn('File de revue — opérations non comptabilisées', screen)
        self.assertIn("Actualiser la file de revue", screen)
        self.assertIn("Aucun de ces éléments ne modifie les soldes", screen)

    def test_commission_cannot_exceed_transaction_amount(self):
        engine = read("core/shared/src/main/java/com/naxa/core/accounting/KioskoAccountingEngine.kt")
        tests = read("core/shared/src/test/java/com/naxa/core/accounting/KioskoAccountingEngineTest.kt")
        self.assertIn("operation.commissionXaf > operation.amountXaf", engine)
        self.assertIn("commissionCannotExceedTransactionAmount", tests)
        self.assertIn("INVALID_COMMISSION", tests)

    def test_sensitive_sms_are_routed_to_manual_review_not_remote_ai(self):
        router = read("core/shared/src/main/java/com/naxa/core/sms/KioskoSmsAiRoutingPolicy.kt")
        repository = read("core/shared/src/main/java/com/naxa/core/offline/KioskoSmsAccountingRepository.kt")
        tests = read("core/shared/src/test/java/com/naxa/core/sms/KioskoSmsAiRoutingPolicyTest.kt")
        self.assertIn('[SECRET_DATA]', router)
        self.assertIn("RequiresManualReview", router)
        self.assertIn("AI_BLOCKED_SENSITIVE_CONTENT", router)
        self.assertIn("is KioskoSmsAiRoute.RequiresManualReview", repository)
        self.assertIn("route.issueCode", repository)
        self.assertIn("secretBearingTransactionRequiresManualReview", tests)


if __name__ == "__main__":
    unittest.main(verbosity=2)
