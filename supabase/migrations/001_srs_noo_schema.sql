-- SRS NOO: Supabase hybrid backend foundation
-- No photo storage. Outlet location is stored as coordinates only.
-- Apply in Supabase SQL Editor. Keep raw NIK on-device; only upload a full SHA-256 fingerprint.

create extension if not exists pgcrypto;

create table if not exists public.profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  display_name text not null default '',
  role text not null default 'sales' check (role in ('sales', 'admin')),
  active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);

create table if not exists public.outlets (
  id uuid primary key default gen_random_uuid(),
  client_id uuid not null,
  owner_user_id uuid not null references auth.users(id),
  customer_code text not null default '',
  division text not null default '',
  store_name text not null,
  address text not null default '',
  village text not null default '',
  district text not null default '',
  province_code text not null default '',
  province text not null default '',
  regency_code text not null default '',
  regency text not null default '',
  district_code text not null default '',
  village_code text not null default '',
  payment text not null default 'Tunai',
  invoice_limit text not null default '',
  rupiah_limit text not null default '',
  owner_name text not null default '',
  nik_hash text not null check (nik_hash ~ '^[0-9a-f]{64}$'),
  phone text not null default '',
  latitude double precision,
  longitude double precision,
  gps_accuracy_m real,
  gps_captured_at timestamptz,
  status text not null default 'Draft'
    check (status in ('Draft', 'Diajukan', 'Disetujui', 'Ditolak')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  submitted_at timestamptz,
  verified_at timestamptz,
  verified_by uuid references auth.users(id),
  rejection_note text,
  unique (owner_user_id, client_id),
  constraint outlet_latitude_valid check (latitude is null or latitude between -90 and 90),
  constraint outlet_longitude_valid check (longitude is null or longitude between -180 and 180),
  constraint outlet_gps_pair check ((latitude is null) = (longitude is null))
);

-- Global duplicate prevention across devices without storing raw NIK.
create unique index if not exists outlets_nik_hash_unique on public.outlets (nik_hash);
create index if not exists outlets_owner_updated_idx on public.outlets (owner_user_id, updated_at desc);
create index if not exists outlets_status_updated_idx on public.outlets (status, updated_at desc);
create index if not exists outlets_geo_idx on public.outlets (latitude, longitude)
  where latitude is not null and longitude is not null;

create table if not exists public.audit_logs (
  id bigint generated always as identity primary key,
  outlet_id uuid not null references public.outlets(id) on delete cascade,
  actor_user_id uuid references auth.users(id),
  action text not null,
  detail text not null default '',
  created_at timestamptz not null default now()
);
create index if not exists audit_logs_outlet_created_idx on public.audit_logs (outlet_id, created_at desc);

create table if not exists public.notifications (
  id bigint generated always as identity primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  outlet_id uuid references public.outlets(id) on delete cascade,
  title text not null,
  body text not null default '',
  read_at timestamptz,
  created_at timestamptz not null default now()
);
create index if not exists notifications_user_created_idx on public.notifications (user_id, created_at desc);

create or replace function public.is_admin()
returns boolean
language sql
stable
security definer
set search_path = public
as $$
  select exists (
    select 1 from public.profiles
    where id = auth.uid() and role = 'admin' and active = true
  );
$$;

create or replace function public.touch_updated_at()
returns trigger
language plpgsql
as $$
begin
  new.updated_at = now();
  return new;
end;
$$;

drop trigger if exists profiles_touch_updated_at on public.profiles;
create trigger profiles_touch_updated_at before update on public.profiles
for each row execute function public.touch_updated_at();

drop trigger if exists outlets_touch_updated_at on public.outlets;
create trigger outlets_touch_updated_at before update on public.outlets
for each row execute function public.touch_updated_at();

create or replace function public.create_profile_for_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
begin
  insert into public.profiles (id, display_name)
  values (new.id, coalesce(new.raw_user_meta_data ->> 'display_name', ''));
  return new;
end;
$$;

drop trigger if exists on_auth_user_created_profile on auth.users;
create trigger on_auth_user_created_profile
after insert on auth.users
for each row execute function public.create_profile_for_new_user();

alter table public.profiles enable row level security;
alter table public.outlets enable row level security;
alter table public.audit_logs enable row level security;
alter table public.notifications enable row level security;

drop policy if exists "profiles read self or admin" on public.profiles;
create policy "profiles read self or admin" on public.profiles
for select to authenticated using (id = auth.uid() or public.is_admin());

-- Only admins may change profile fields or roles. Users cannot promote themselves.
drop policy if exists "profiles update self or admin" on public.profiles;
drop policy if exists "profiles admin update" on public.profiles;
create policy "profiles admin update" on public.profiles
for update to authenticated using (public.is_admin())
with check (public.is_admin());

drop policy if exists "outlets read owner or admin" on public.outlets;
create policy "outlets read owner or admin" on public.outlets
for select to authenticated using (owner_user_id = auth.uid() or public.is_admin());

drop policy if exists "sales create own outlet" on public.outlets;
create policy "sales create own outlet" on public.outlets
for insert to authenticated
with check (owner_user_id = auth.uid() and status in ('Draft', 'Diajukan'));

drop policy if exists "sales update own unverified outlet" on public.outlets;
create policy "sales update own unverified outlet" on public.outlets
for update to authenticated
using (owner_user_id = auth.uid() and status in ('Draft', 'Ditolak'))
with check (owner_user_id = auth.uid() and status in ('Draft', 'Diajukan', 'Ditolak'));

drop policy if exists "admin update any outlet" on public.outlets;
create policy "admin update any outlet" on public.outlets
for update to authenticated using (public.is_admin())
with check (public.is_admin());

drop policy if exists "audit read owner or admin" on public.audit_logs;
create policy "audit read owner or admin" on public.audit_logs
for select to authenticated
using (public.is_admin() or exists (
  select 1 from public.outlets o
  where o.id = outlet_id and o.owner_user_id = auth.uid()
));

drop policy if exists "audit insert actor" on public.audit_logs;
create policy "audit insert actor" on public.audit_logs
for insert to authenticated with check (actor_user_id = auth.uid());

drop policy if exists "notifications read own" on public.notifications;
create policy "notifications read own" on public.notifications
for select to authenticated using (user_id = auth.uid() or public.is_admin());

drop policy if exists "notifications update own" on public.notifications;
create policy "notifications update own" on public.notifications
for update to authenticated using (user_id = auth.uid())
with check (user_id = auth.uid());

-- Admin role must be granted deliberately after the user signs up:
-- update public.profiles set role = 'admin' where id = '<auth-user-uuid>';
