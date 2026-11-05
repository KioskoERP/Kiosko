-- HISTORICAL LEDGER CHECKPOINT 0006.
-- Explicitly superseded by supabase/migrations/20261101130300_prompt_03_security_rls.sql.
-- The original policy-rewiring payload is absent from the repository.
-- Prompt 0.3 atomically removes managed-table policies and installs the
-- current policy matrix on a clean replay. This marker preserves version order.
SELECT 1;
