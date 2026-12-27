-- 知行 KnowDo：tasks / user_state 每次修改都自动更新 updated_at（2026-12-28）
--
-- 为什么：App 同步代码（SbMapper.toRow 注释）一直假设服务端会在修改时更新
-- updated_at，但库里只有 default now()（只在插入时生效），没有更新触发器。
-- 实测（2026-12-27）：user_state.updated_at 停在 2026-10-24；今天点过完成的任务
-- updated_at 仍是旧值。后果：同一批任务每轮同步都被当成「本地更新」重推（一天
-- 约 1600 次写），App 也没法只拉改动部分，只能每次整份拉。
--
-- 做什么：加一个触发器函数，两张表每次 UPDATE（含 upsert 的冲突更新）都把
-- updated_at 设为 now()。不加 WHEN 条件：内容没变的写也更新时间，App 才能在
-- 写后看到时间变新、确认触发器在（见 SbSync.noteServerBump）。插入仍走 default now()。
-- 不改任何列、不动任何数据、不改 RLS。
--
-- App 端：新版 App 自己检测触发器是否生效，生效前行为与旧版一致（整份拉取）；
-- 旧版 App 装着也不受影响（它本来就不写 updated_at）。
--
-- 回滚：
--   drop trigger if exists tasks_touch_updated_at on public.tasks;
--   drop trigger if exists user_state_touch_updated_at on public.user_state;
--   drop function if exists public.knowdo_touch_updated_at();

create or replace function public.knowdo_touch_updated_at()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  new.updated_at := now();
  return new;
end;
$$;

drop trigger if exists tasks_touch_updated_at on public.tasks;
create trigger tasks_touch_updated_at
  before update on public.tasks
  for each row execute function public.knowdo_touch_updated_at();

drop trigger if exists user_state_touch_updated_at on public.user_state;
create trigger user_state_touch_updated_at
  before update on public.user_state
  for each row execute function public.knowdo_touch_updated_at();
