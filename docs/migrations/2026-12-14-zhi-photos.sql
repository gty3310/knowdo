-- 「知」笔记照片（issue #25）云端草案 —— 未应用，执行由发版流程经 Management API 统一做
-- 客户端口径：照片表只存相对路径＋后端标记（backend），读写经 PhotoBackend 接口，
-- 当前实现 SupabaseStorageBackend（标记 sb），日后迁 Cloudflare R2 时只换接口实现，
-- 表结构、路径、同步协议、UI 均不动。路径规则：<user_id>/<photo_id>.jpg，
-- 缩略图 <user_id>/<photo_id>_t.jpg（不含桶名、不含 owner，归属与路径解耦）。

create table public.zhi_photos (
  id          uuid primary key,                      -- 客户端生成
  user_id     uuid not null default auth.uid() references auth.users(id) on delete cascade,
  owner_type  text not null check (owner_type in ('principle','question','person')),
  owner_id    text not null,                         -- 与 zhi_links.a_id 同用 text
  path        text not null,                         -- 相对路径，不含桶名
  thumb_path  text,                                  -- 缩略图相对路径，可空（缺则退回 path）
  backend     text not null default 'sb' check (backend in ('sb','r2')),
  sort        int  not null default 0,
  width int, height int, bytes int,
  hash        text,                                  -- 压缩产物 sha-256（去重用）
  created_at  timestamptz not null default now(),
  updated_at  timestamptz not null default now(),
  deleted_at  timestamptz                            -- 软删墓碑；非空即已删
);
create index zhi_photos_owner on public.zhi_photos (user_id, owner_type, owner_id);
alter table public.zhi_photos enable row level security;
create policy zp_sel on public.zhi_photos for select to authenticated using (user_id = auth.uid());
create policy zp_ins on public.zhi_photos for insert to authenticated with check (user_id = auth.uid());
create policy zp_upd on public.zhi_photos for update to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());
-- 故意不建 delete 策略：只许软删，客户端物理删不掉行

-- 条目删除连带（服务端兜底）：三张条目表各挂 after delete 触发器，把该条目未删的
-- 照片行置墓碑。现有条目删除是硬删，任何删除路径（本机、别的设备、助手侧）都经此连带。
create function public.zhi_photos_owner_gone() returns trigger language plpgsql security invoker as $$
begin
  update public.zhi_photos set deleted_at = now(), updated_at = now()
   where user_id = old.user_id and owner_type = tg_argv[0]
     and owner_id = old.id::text and deleted_at is null;
  return old;
end $$;
create trigger zp_gone_p after delete on public.zhi_principles
  for each row execute function public.zhi_photos_owner_gone('principle');
create trigger zp_gone_q after delete on public.zhi_questions
  for each row execute function public.zhi_photos_owner_gone('question');
create trigger zp_gone_pe after delete on public.zhi_people
  for each row execute function public.zhi_photos_owner_gone('person');

-- Storage 私有桶：只收 JPEG、单对象 ≤1MB
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('zhi-photos', 'zhi-photos', false, 1048576, array['image/jpeg']);

-- 路径首段＝用户 id 供 RLS 判定；for all 含 update（x-upsert 覆盖需要）与 delete（清理对象需要）
create policy zpo_rw on storage.objects for all to authenticated
  using (bucket_id = 'zhi-photos' and (storage.foldername(name))[1] = auth.uid()::text)
  with check (bucket_id = 'zhi-photos' and (storage.foldername(name))[1] = auth.uid()::text);

-- 注意：不要把 zhi_photos 加进 Realtime publication——SupaRealtime 的 zhi_ 前缀路由会
-- 把它误投给知页 applyTable 的 else 分支当关联表解析（见设计稿 3.5.5 / 4.7）。
