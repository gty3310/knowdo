-- 心法云端同步表（XINFA-BLOCKS 11.17，PR 4g）—— 未应用。建表前要先问 Ti：
-- 「要在云端加一张表存你的心法，内容包括正文和提示词，只有你自己能读。加了以后换手机不会丢。可以建吗？」
--
-- 客户端（XinfaCloudSync）先探测这张表：不存在就只存本机，不报错；建好后下一次同步自动补推。
--
-- 两个时刻分开管：
--   edited_at  手机写，用户按保存的那一刻；两边都改了，新的胜出（一样新比 rev，再比 JSON 文本）
--   updated_at 服务器触发器写，每次写入都是 now()；用来增量拉取、写之前查有没有被别人改过
-- 推的时候改已有的行带条件「updated_at 还是我上次看到的」，改到 0 行就先拉下来合并再推，最多 3 次；
-- 新行用普通插入，撞上已有的行同样先拉再合并。不做无条件的整行覆盖。
--
-- 不加进 Realtime publication（免得又费流量）。json 上限 64 KB。
-- 故意不建 delete 策略：删除走墓碑（deleted_at 非空），客户端物理删不掉行；anon 没有任何权限。
--
-- 回滚：
--   drop table if exists public.xinfa_specs;

create table if not exists public.xinfa_specs (
  user_id    uuid not null default auth.uid() references auth.users(id) on delete cascade,
  id         text not null,                                   -- 心法 id（本机 specs.xinfa）
  json       text not null default '' check (octet_length(json) <= 65536),
  rev        int  not null default 0,
  edited_at  timestamptz not null,
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,                                     -- 墓碑；非空即已删
  primary key (user_id, id)
);
create index if not exists xinfa_specs_updated on public.xinfa_specs (user_id, updated_at);

alter table public.xinfa_specs enable row level security;
revoke all on public.xinfa_specs from anon;
create policy xs_sel on public.xinfa_specs for select to authenticated using (user_id = auth.uid());
create policy xs_ins on public.xinfa_specs for insert to authenticated with check (user_id = auth.uid());
create policy xs_upd on public.xinfa_specs for update to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

-- 每次写入（插入和更新）都由服务器把 updated_at 设成 now()：手机钟不准也不会漏拉
create or replace function public.xinfa_specs_touch() returns trigger
language plpgsql set search_path = '' as $$
begin
  new.updated_at := now();
  return new;
end;
$$;
drop trigger if exists xinfa_specs_touch on public.xinfa_specs;
create trigger xinfa_specs_touch before insert or update on public.xinfa_specs
  for each row execute function public.xinfa_specs_touch();
