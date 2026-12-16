-- Apply after the gateway and authorization changes have been deployed.
-- Uses the existing NRD Vault capability; no new credentials or public job routes.
-- 07:00 UTC = 04:00 Natal (America/Fortaleza).
select cron.schedule('nrd-acptech-campaigns-daily','0 7 * * *',$job$
  select net.http_post(
    url := 'https://kkayksyzksexoarpfxyj.supabase.co/functions/v1/nrd-price-gateway',
    headers := jsonb_build_object('Content-Type','application/json','x-nrd-scheduler-token',
      (select decrypted_secret from vault.decrypted_secrets where name='nrd_promotion_scheduler_token')),
    body := '{"operation":"master_campaigns_tick"}'::jsonb,
    timeout_milliseconds := 120000
  ) where exists (select 1 from vault.secrets where name='nrd_promotion_scheduler_token');
$job$);
