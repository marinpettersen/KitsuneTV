-- KitsuneTV: izinkan baris 'settings' (pengaturan AI terenkripsi di perangkat) di sync_items.
-- Jalankan sekali di Supabase SQL Editor setelah 20261128000000_sync_items.sql.
-- Isi data hanya {"enc": "..."}: server tidak bisa membaca API key.

alter table public.sync_items drop constraint if exists sync_items_kind_check;
alter table public.sync_items add constraint sync_items_kind_check
  check (kind in ('history', 'progress', 'bookmark', 'settings'));

notify pgrst, 'reload schema';
