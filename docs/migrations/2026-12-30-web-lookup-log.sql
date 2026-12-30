-- 心法「上网」积木的次数记录（XINFA-BLOCKS B7）。待用户点头后随 web-lookup 函数一起上线。
-- 只记谁、哪一类、什么时候，不记查了什么。开 RLS 且不建任何策略：只有云端函数（service_role）能读写。
create table if not exists public.web_lookup_log (
  id         bigint generated always as identity primary key,
  user_id    uuid not null references auth.users (id) on delete cascade,
  kind       text not null check (kind in ('search', 'page', 'weather')),
  created_at timestamptz not null default now()
);
create index if not exists web_lookup_log_recent on public.web_lookup_log (created_at, user_id);
alter table public.web_lookup_log enable row level security;
-- 回退：
--   drop table if exists public.web_lookup_log;
