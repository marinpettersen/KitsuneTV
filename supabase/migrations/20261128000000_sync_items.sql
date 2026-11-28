-- KitsuneTV: sinkron riwayat, progres dan favorit antar perangkat.
-- Jalankan sekali di Supabase SQL Editor (atau `supabase db push`).
--
-- Tanpa akun/login: tiap perangkat mengirim header `x-sync-code` (kode acak >= 32 karakter).
-- Baris hanya bisa dibaca/ditulis oleh pemegang kode yang sama (pemilik = sha256 kode).
-- Hapus dicatat sebagai tombstone (deleted = true), bukan DELETE.

create extension if not exists pgcrypto with schema extensions;

create or replace function public.sync_code() returns text
language sql stable set search_path = '' as $$
  select coalesce(current_setting('request.headers', true)::json ->> 'x-sync-code', '')
$$;

create or replace function public.sync_owner() returns text
language sql stable set search_path = '' as $$
  select encode(extensions.digest(public.sync_code(), 'sha256'), 'hex')
$$;

create table if not exists public.sync_items (
  owner      text        not null default public.sync_owner(),
  kind       text        not null check (kind in ('history', 'progress', 'bookmark')),
  item_key   text        not null check (length(item_key) between 1 and 300),
  data       jsonb       not null default '{}'::jsonb check (length(data::text) <= 4000),
  deleted    boolean     not null default false,
  updated_at timestamptz not null,
  synced_at  timestamptz not null default now(),
  primary key (owner, kind, item_key)
);
create index if not exists sync_items_owner_synced on public.sync_items (owner, synced_at);

-- Last-write-wins: perubahan yang lebih lama dari yang tersimpan diabaikan.
-- synced_at selalu jam server, dipakai perangkat sebagai kursor tarik data.
create or replace function public.sync_items_lww() returns trigger
language plpgsql set search_path = '' as $$
begin
  if tg_op = 'UPDATE' and new.updated_at <= old.updated_at then
    return null;
  end if;
  new.synced_at := clock_timestamp();  -- unik per baris, bukan waktu awal transaksi
  return new;
end $$;

drop trigger if exists sync_items_lww on public.sync_items;
create trigger sync_items_lww before insert or update on public.sync_items
  for each row execute function public.sync_items_lww();

alter table public.sync_items enable row level security;

drop policy if exists sync_items_select on public.sync_items;
drop policy if exists sync_items_insert on public.sync_items;
drop policy if exists sync_items_update on public.sync_items;
create policy sync_items_select on public.sync_items for select to anon
  using (length(public.sync_code()) >= 32 and owner = public.sync_owner());
create policy sync_items_insert on public.sync_items for insert to anon
  with check (length(public.sync_code()) >= 32 and owner = public.sync_owner());
create policy sync_items_update on public.sync_items for update to anon
  using (length(public.sync_code()) >= 32 and owner = public.sync_owner())
  with check (length(public.sync_code()) >= 32 and owner = public.sync_owner());

revoke all on public.sync_items from anon, authenticated;
grant select, insert, update on public.sync_items to anon;
