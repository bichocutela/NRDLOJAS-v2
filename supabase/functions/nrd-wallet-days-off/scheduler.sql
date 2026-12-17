-- Stage the Mestre pilot without enabling issuance. Dedicated random values
-- never leave Postgres. The function reads only the object seed and token digest.
do $bootstrap$
declare
  new_token text;
begin
  if not exists (select 1 from public.nrd_promotion_cache where key='wallet_days_off_pilot') then
    new_token := encode(extensions.gen_random_bytes(32),'hex');
    perform vault.create_secret(new_token,'nrd_wallet_refresh_secret','Restrito à sincronização do piloto de folgas');
    perform public.nrd_cache_write('wallet_days_off_pilot',
      jsonb_build_object('enabled',false,'masterUid',null,
        'objectKey',encode(extensions.gen_random_bytes(32),'hex'),
        'refreshHash',encode(extensions.digest(convert_to(new_token,'UTF8'),'sha256'),'hex')),
      0,'insert',null);
  end if;
end
$bootstrap$;
-- The embedded gateway JWT is the public anon key present in the PWA.
-- The privileged job token is read from Vault at execution, not stored in the schedule.
select cron.schedule('nrd-wallet-days-off-pilot','*/15 * * * *',$job$
  select net.http_post(
    url := 'https://kkayksyzksexoarpfxyj.supabase.co/functions/v1/nrd-wallet-days-off?action=refresh',
    headers := jsonb_build_object('Content-Type','application/json',
      'Authorization','Bearer eyJhbGciOiJIUzI1NiIsInR5cCI6IkpXVCJ9.eyJpc3MiOiJzdXBhYmFzZSIsInJlZiI6ImtrYXlrc3l6a3NleG9hcnBmeHlqIiwicm9sZSI6ImFub24iLCJpYXQiOjE3ODYxNTUzNTQsImV4cCI6MjEwMTczMTM1NH0.LQr5D-2BRg_BZYJg4ImCwIZguVcb0P0U6CwLwsJUV-w',
      'x-nrd-wallet-job', token.decrypted_secret),
    body := '{}'::jsonb,
    timeout_milliseconds := 20000
  )
  from vault.decrypted_secrets token
  join public.nrd_promotion_cache cfg on cfg.key='wallet_days_off_pilot'
  where token.name='nrd_wallet_refresh_secret'
    and cfg.payload->'enabled' = 'true'::jsonb
    and coalesce(cfg.payload->>'masterUid','') <> '';
$job$);
