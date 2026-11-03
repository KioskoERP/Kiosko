-- Historical migration 0007 — foreign-key lookup indexes reconstructed
-- from the deployed PostgreSQL catalog. All statements are replay-safe.
CREATE INDEX IF NOT EXISTS audit_events_actor_user_id_idx
  ON public.audit_events(actor_user_id);
CREATE INDEX IF NOT EXISTS organization_members_user_id_idx
  ON public.organization_members(user_id);
CREATE INDEX IF NOT EXISTS payment_records_organization_id_idx
  ON public.payment_records(organization_id);
CREATE INDEX IF NOT EXISTS payment_records_subscription_id_idx
  ON public.payment_records(subscription_id);
CREATE INDEX IF NOT EXISTS subscriptions_plan_id_idx
  ON public.subscriptions(plan_id);
