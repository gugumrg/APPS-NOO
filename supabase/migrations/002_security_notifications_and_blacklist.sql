-- SRS NOO hardening migration.
-- Run after 001_srs_noo_schema.sql. Raw NIK values must never be stored here.

create table if not exists public.nik_blacklist (
  nik_hash text primary key check (nik_hash ~ '^[0-9a-f]{64}$'),
  source text not null default 'ALL CUST',
  created_at timestamptz not null default now()
);

alter table public.nik_blacklist enable row level security;
revoke all on table public.nik_blacklist from anon, authenticated;

-- Admins may also create an outlet under their own account.
drop policy if exists "admin create own outlet" on public.outlets;
create policy "admin create own outlet" on public.outlets
for insert to authenticated
with check (public.is_admin() and owner_user_id = auth.uid() and status in ('Draft', 'Diajukan'));

-- Sales may edit their own Draft or rejected records, but may not set a rejected
-- or approved status themselves. Only an Admin can approve/reject.
drop policy if exists "sales update own unverified outlet" on public.outlets;
create policy "sales update own unverified outlet" on public.outlets
for update to authenticated
using (owner_user_id = auth.uid() and status in ('Draft', 'Ditolak'))
with check (owner_user_id = auth.uid() and status in ('Draft', 'Diajukan'));

-- An audit row must refer to an outlet the actor owns, unless the actor is Admin.
drop policy if exists "audit insert actor" on public.audit_logs;
create policy "audit insert actor" on public.audit_logs
for insert to authenticated
with check (
  actor_user_id = auth.uid()
  and (
    public.is_admin()
    or exists (
      select 1 from public.outlets o
      where o.id = outlet_id and o.owner_user_id = auth.uid()
    )
  )
);

create or replace function public.validate_outlet_write()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  -- Prevent a client from impersonating another owner or changing server-side
  -- verification fields. Admins can make verified status transitions.
  if auth.role() = 'authenticated' and not public.is_admin() then
    if tg_op = 'UPDATE' then
      if new.owner_user_id is distinct from old.owner_user_id
         or new.client_id is distinct from old.client_id then
        raise exception 'Outlet ownership and client_id are immutable'
          using errcode = '42501';
      end if;
      if new.verified_at is distinct from old.verified_at
         or new.verified_by is distinct from old.verified_by
         or new.rejection_note is distinct from old.rejection_note then
        raise exception 'Only an Admin can change verification fields'
          using errcode = '42501';
      end if;
      if old.status = 'Ditolak' and new.status in ('Draft', 'Diajukan') then
        new.verified_at := null;
        new.verified_by := null;
        new.rejection_note := null;
      end if;
    else
      new.verified_at := null;
      new.verified_by := null;
      new.rejection_note := null;
    end if;
  end if;

  -- Apply the ALL CUST blacklist to every device before accepting an outlet.
  if exists (
    select 1 from public.nik_blacklist b
    where b.nik_hash = new.nik_hash
  ) then
    raise exception 'NIK fingerprint is blocked by the ALL CUST master blacklist'
      using errcode = '23505',
            constraint = 'outlets_nik_blacklist_blocked';
  end if;

  -- Every non-draft submission must carry a fresh and accurate GPS fix.
  if new.status <> 'Draft' then
    if new.latitude is null
       or new.longitude is null
       or new.gps_accuracy_m is null
       or new.gps_accuracy_m < 0
       or new.gps_accuracy_m > 100
       or new.gps_captured_at is null
       or new.gps_captured_at < now() - interval '10 minutes'
       or new.gps_captured_at > now() + interval '1 minute' then
      raise exception 'A valid GPS fix (accuracy <= 100 m, age <= 10 minutes) is required'
        using errcode = '23514',
              constraint = 'outlets_submission_requires_fresh_gps';
    end if;
  end if;

  if new.status = 'Diajukan'
     and (tg_op = 'INSERT' or old.status is distinct from new.status) then
    new.submitted_at := now();
  end if;

  if tg_op = 'UPDATE'
     and public.is_admin()
     and new.status in ('Disetujui', 'Ditolak')
     and old.status is distinct from new.status then
    new.verified_at := now();
    new.verified_by := auth.uid();
  end if;

  return new;
end;
$$;

drop trigger if exists outlets_validate_write on public.outlets;
create trigger outlets_validate_write
before insert or update on public.outlets
for each row execute function public.validate_outlet_write();

-- Record every create/update and create in-app notifications on submission
-- and on Admin decisions. No external push service is required for this table.
create or replace function public.record_outlet_activity()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
  v_action text;
  v_detail text;
begin
  if tg_op = 'INSERT' then
    v_action := 'NOO dibuat';
    v_detail := 'Pengajuan NOO dibuat';
  elsif old.status is distinct from new.status then
    v_action := 'Status berubah';
    v_detail := 'Status berubah: ' || old.status || ' -> ' || new.status;
  else
    v_action := 'NOO diperbarui';
    v_detail := 'Data outlet diperbarui';
  end if;

  insert into public.audit_logs(outlet_id, actor_user_id, action, detail)
  values (new.id, auth.uid(), v_action, v_detail);

  if new.status = 'Diajukan'
     and (tg_op = 'INSERT' or old.status is distinct from new.status) then
    insert into public.notifications(user_id, outlet_id, title, body)
    select p.id, new.id, 'Pengajuan NOO baru', new.store_name || ' menunggu verifikasi.'
    from public.profiles p
    where p.role = 'admin' and p.active = true;
  elsif tg_op = 'UPDATE'
        and old.status is distinct from new.status
        and new.status in ('Disetujui', 'Ditolak') then
    insert into public.notifications(user_id, outlet_id, title, body)
    values (
      new.owner_user_id,
      new.id,
      case when new.status = 'Disetujui' then 'NOO disetujui' else 'NOO ditolak' end,
      new.store_name || ': status pengajuan berubah menjadi ' || new.status || '.'
    );
  end if;

  return new;
end;
$$;

drop trigger if exists outlets_record_activity on public.outlets;
create trigger outlets_record_activity
after insert or update on public.outlets
for each row execute function public.record_outlet_activity();

-- Admin may read all audit rows; Sales may read their own through the existing
-- SELECT policy. Notification rows remain readable only by their recipient/Admin.
