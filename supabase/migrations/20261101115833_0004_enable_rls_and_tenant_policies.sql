-- HISTORICAL LEDGER CHECKPOINT 0004.
-- Explicitly superseded by supabase/migrations/20261101130300_prompt_03_security_rls.sql.
-- The original intermediate policy payload is absent from the repository.
-- Prompt 0.3 later replaces the complete managed-table policy set on a clean
-- migration replay. This marker preserves the already-applied Supabase version
-- without inventing an intermediate policy definition.
SELECT 1;
