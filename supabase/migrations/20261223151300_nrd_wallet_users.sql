-- Separate owner registry, no dates or Google email. Private server-only RPC.
create table if not exists public.nrd_wallet_users (
  uid text primary key check (uid ~ '^[A-Za-z0-9_-]{1,128}$'),
  object_key text not null unique default encode(extensions.gen_random_bytes(32),'hex') check (object_key ~ '^[a-f0-9]{64}$'),
  requested_at timestamptz not null default now(),next_sync_at timestamptz,
  confirmed boolean not null default false,lease_token uuid,lease_until timestamptz
);
alter table public.nrd_wallet_users enable row level security;
revoke all on public.nrd_wallet_users from public,anon,authenticated;
grant select,insert,update on public.nrd_wallet_users to service_role;
create index if not exists nrd_wallet_users_due on public.nrd_wallet_users(next_sync_at) where next_sync_at is not null;
create or replace function public.nrd_wallet_users_claim(p_uid text,p_create boolean)
returns table(uid text,object_key text,lease_token uuid)
language plpgsql security invoker set search_path=public,pg_catalog as $$
begin
  if p_uid is not null and p_uid !~ '^[A-Za-z0-9_-]{1,128}$' then raise exception 'invalid owner'; end if;
  if p_create and p_uid is not null then
    insert into public.nrd_wallet_users(uid) values(p_uid) on conflict on constraint nrd_wallet_users_pkey do nothing;
  end if;
  return query
  with chosen as (
    select w.uid from public.nrd_wallet_users w
      where (w.lease_until is null or w.lease_until<now())
        and ((p_uid is not null and w.uid=p_uid) or (p_uid is null and w.next_sync_at<=now()))
      order by w.next_sync_at nulls last,w.uid limit case when p_uid is null then 4 else 1 end for update skip locked
  ), claimed as (
    update public.nrd_wallet_users w set lease_token=gen_random_uuid(),lease_until=now()+interval '3 minutes'
    from chosen where w.uid=chosen.uid returning w.uid,w.object_key,w.lease_token
  )
  select claimed.uid,claimed.object_key,claimed.lease_token from claimed;
end $$;
revoke all on function public.nrd_wallet_users_claim(text,boolean) from public,anon,authenticated;
grant execute on function public.nrd_wallet_users_claim(text,boolean) to service_role;
create or replace function public.nrd_wallet_users_finish(p_uid text,p_lease uuid,p_result text)
returns boolean language plpgsql security invoker set search_path=public,pg_catalog as $$
begin
  if p_result not in ('updated','current','requested','not-enrolled','no-dates','denied','error') then raise exception 'invalid outcome'; end if;
  update public.nrd_wallet_users w set
    next_sync_at=case
      when p_result in ('updated','current','requested','error') then now()+interval '15 minutes'
      when p_result='not-enrolled' and not w.confirmed and w.requested_at>now()-interval '24 hours' then now()+interval '15 minutes'
      else null end,
    confirmed=case when p_result in ('updated','current') then true when p_result in ('requested','not-enrolled','denied') then false else w.confirmed end,
    requested_at=case when p_result='requested' then now() else w.requested_at end,
    lease_token=null,lease_until=null
  where w.uid=p_uid and w.lease_token=p_lease;
  return found;
end $$;
revoke all on function public.nrd_wallet_users_finish(text,uuid,text) from public,anon,authenticated;
grant execute on function public.nrd_wallet_users_finish(text,uuid,text) to service_role;
-- Preserve the pilot schedule; reuse its existing Vault-backed transport only.
do $$
declare command_text text;
begin
  select command into command_text from cron.job where jobname='nrd-wallet-days-off-pilot';
  if command_text is null or position('/functions/v1/nrd-wallet-days-off?action=refresh' in command_text)=0 then
    raise exception 'pilot scheduler missing or incompatible';
  end if;
  perform cron.schedule('nrd-wallet-days-off-users','* * * * *',
    replace(command_text,'/functions/v1/nrd-wallet-days-off?action=refresh','/functions/v1/nrd-wallet-days-off-users?action=refresh'));
end $$;
