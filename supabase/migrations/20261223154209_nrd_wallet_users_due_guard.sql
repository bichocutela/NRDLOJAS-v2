-- Avoid network calls when no enrolled wallet is due; keep pilot job unchanged.
do $$
declare command_text text;
begin
  select command into command_text from cron.job where jobname='nrd-wallet-days-off-users';
  if command_text is null or position('/functions/v1/nrd-wallet-days-off-users?action=refresh' in command_text)=0 or command_text !~ ';[[:space:]]*$' then
    raise exception 'wallet users scheduler missing or incompatible';
  end if;
  if position('exists (select 1 from public.nrd_wallet_users' in command_text)=0 then
    command_text:=regexp_replace(command_text,';[[:space:]]*$',' and exists (select 1 from public.nrd_wallet_users w where w.next_sync_at<=now() and (w.lease_until is null or w.lease_until<now()));');
    perform cron.schedule('nrd-wallet-days-off-users','* * * * *',command_text);
  end if;
end $$;
