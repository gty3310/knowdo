-- 心法集市 —— 未应用。建之前要先问 Ti
--
-- 做什么：加三张表和七个函数。手机不能直接读写这三张表（开了行级权限、不建任何策略、收回全部表权限），
-- 只能调下面的函数。函数从不返回任何账号标识（user_id、邮箱）。
--
--   xinfa_market          公开的心法：昵称、名字、正文、积木 JSON、标签、几人拿过
--   xinfa_market_takes    谁拿过哪一条（一人一条只算一次；只用来数人数，没有函数能读出来）
--   xinfa_market_reports  谁举报过哪一条（只记下；要下架就把 hidden 改成 true）
--
-- 谁能做什么：
--   没登录（anon）          什么都不能
--   登录的人                看所有公开的、发布/更新/撤下自己的、拿、举报
--
-- 客户端在表建好之前调函数会得到 404，界面提示「集市还没开」，别的功能不受影响。
-- 不加进 Realtime publication。
--
-- 回滚：
--   drop function if exists public.xinfa_market_list(text, text, text, int, int), public.xinfa_market_get(uuid),
--     public.xinfa_market_mine(), public.xinfa_market_publish(text, text, text, text[]),
--     public.xinfa_market_unpublish(text), public.xinfa_market_take(uuid), public.xinfa_market_report(uuid);
--   drop table if exists public.xinfa_market_reports, public.xinfa_market_takes, public.xinfa_market;

create table if not exists public.xinfa_market (
  id         uuid primary key default gen_random_uuid(),
  owner      uuid not null references auth.users(id) on delete cascade,
  source_id  text not null check (char_length(source_id) between 1 and 80),  -- 发布者本机的心法 id
  nickname   text not null check (char_length(nickname) between 1 and 16),
  name       text not null check (char_length(name) between 1 and 60),
  body       text not null default '',
  spec       text not null check (octet_length(spec) <= 32768),
  tags       text[] not null check (cardinality(tags) between 1 and 3
                                    and tags <@ array['sleep','focus','study','calm','phone']),
  takes      int not null default 0,
  hidden     boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  deleted_at timestamptz,                                    -- 撤下
  unique (owner, source_id)
);

create table if not exists public.xinfa_market_takes (
  market_id uuid not null references public.xinfa_market(id) on delete cascade,
  user_id   uuid not null references auth.users(id) on delete cascade,
  at        timestamptz not null default now(),
  primary key (market_id, user_id)
);

create table if not exists public.xinfa_market_reports (
  market_id uuid not null references public.xinfa_market(id) on delete cascade,
  user_id   uuid not null references auth.users(id) on delete cascade,
  at        timestamptz not null default now(),
  primary key (market_id, user_id)
);

alter table public.xinfa_market enable row level security;
alter table public.xinfa_market_takes enable row level security;
alter table public.xinfa_market_reports enable row level security;
revoke all on public.xinfa_market, public.xinfa_market_takes, public.xinfa_market_reports from public, anon, authenticated;

-- 列表：不带积木 JSON（省出流量）。locks＝这条会不会盖住或锁住手机
create or replace function public.xinfa_market_list(
  p_q text default '', p_tag text default '', p_sort text default 'takes', p_limit int default 30, p_offset int default 0)
returns table (id uuid, nickname text, name text, body text, tags text[], takes int, locks boolean, mine boolean)
language sql stable security definer set search_path = '' as $$
  select m.id, m.nickname, m.name, left(m.body, 80), m.tags, m.takes,
         jsonb_path_exists(m.spec::jsonb, '$.**.b ? (@ == "act.cover" || @ == "act.lock_until")'),
         m.owner = auth.uid()
    from public.xinfa_market m
   where auth.uid() is not null
     and m.deleted_at is null and not m.hidden
     and (coalesce(p_tag, '') = '' or p_tag = any (m.tags))
     and (coalesce(p_q, '') = ''
          or position(lower(p_q) in lower(m.name || ' ' || m.body || ' ' || m.nickname)) > 0)
   order by case when p_sort = 'new' then 0 else m.takes end desc, m.created_at desc, m.id
   limit least(greatest(coalesce(p_limit, 30), 1), 50)
  offset greatest(coalesce(p_offset, 0), 0)
$$;

create or replace function public.xinfa_market_get(p_id uuid)
returns table (id uuid, nickname text, name text, body text, tags text[], takes int, spec text, mine boolean,
               updated_at timestamptz)
language sql stable security definer set search_path = '' as $$
  select m.id, m.nickname, m.name, m.body, m.tags, m.takes, m.spec, m.owner = auth.uid(), m.updated_at
    from public.xinfa_market m
   where auth.uid() is not null and m.id = p_id and m.deleted_at is null and not m.hidden
$$;

-- 自己发布着的（发布页拿昵称和标签、「我的」上显示几人拿过）
create or replace function public.xinfa_market_mine()
returns table (id uuid, source_id text, nickname text, tags text[], takes int, hidden boolean)
language sql stable security definer set search_path = '' as $$
  select m.id, m.source_id, m.nickname, m.tags, m.takes, m.hidden
    from public.xinfa_market m
   where m.owner = auth.uid() and m.deleted_at is null
   order by m.updated_at desc
$$;

-- 发布和更新。名字、正文从积木 JSON 里取，免得两处对不上
create or replace function public.xinfa_market_publish(p_source_id text, p_nickname text, p_spec text, p_tags text[])
returns uuid
language plpgsql security definer set search_path = '' as $$
declare
  me uuid := auth.uid();
  j jsonb;
  nick text := btrim(coalesce(p_nickname, ''));
  out_id uuid;
begin
  if me is null then raise exception 'not_logged_in'; end if;
  if char_length(nick) not between 1 and 16 or nick ~ '@' or nick ~ '[0-9]{6,}'
     or nick ~ '[\u0001-\u001F\u007F-\u009F\u00AD\u200B-\u200F\u2028-\u202F\u2060-\u206F\uFEFF]' then
    raise exception 'bad_nickname';
  end if;
  -- 昵称不许和别人的一样（不分大小写），免得冒充
  perform pg_advisory_xact_lock(hashtextextended('nick:' || lower(nick), 0));
  if exists (select 1 from public.xinfa_market m where m.owner <> me and lower(m.nickname) = lower(nick)) then
    raise exception 'nickname_taken';
  end if;
  -- 有被下架内容的人不能换个编号重新发
  if exists (select 1 from public.xinfa_market m where m.owner = me and m.hidden) then
    raise exception 'blocked';
  end if;
  if p_spec is null or octet_length(p_spec) > 32768 then raise exception 'too_big'; end if;
  j := p_spec::jsonb;
  if jsonb_typeof(j) <> 'object' then raise exception 'bad_spec'; end if;
  -- 只收认识的这几样：账号、名单、开关状态之类塞不进来
  if exists (select 1 from jsonb_object_keys(j) k
              where k not in ('v', 'id', 'name', 'body', 'triggers', 'steps', 'limits', 'lock_while')) then
    raise exception 'bad_spec';
  end if;
  -- 能上网的积木不收：别人写的心法不能把拿走者的日记之类送出去
  if jsonb_path_exists(j, '$.**.b ? (@ starts with "net." || @ starts with "conn.")') then
    raise exception 'has_net';
  end if;
  -- 一个人最多公开 30 条
  perform pg_advisory_xact_lock(hashtextextended(me::text, 0));
  if (select count(*) from public.xinfa_market m
       where m.owner = me and m.deleted_at is null and m.source_id <> p_source_id) >= 30 then
    raise exception 'too_many';
  end if;
  -- 连撤下的一起最多 100 行，免得反复发、撤把库撑大
  if (select count(*) from public.xinfa_market m where m.owner = me and m.source_id <> p_source_id) >= 100 then
    raise exception 'too_many';
  end if;
  insert into public.xinfa_market as m (owner, source_id, nickname, name, body, spec, tags)
  values (me, p_source_id, nick, btrim(coalesce(j ->> 'name', '')), coalesce(j ->> 'body', ''), p_spec, p_tags)
  on conflict (owner, source_id) do update
    set nickname = excluded.nickname, name = excluded.name, body = excluded.body, spec = excluded.spec,
        tags = excluded.tags, deleted_at = null, updated_at = now()
  returning m.id into out_id;
  -- 一个人一个昵称
  update public.xinfa_market m set nickname = nick where m.owner = me and m.nickname <> nick;
  return out_id;
end;
$$;

create or replace function public.xinfa_market_unpublish(p_source_id text)
returns void
language sql security definer set search_path = '' as $$
  update public.xinfa_market set deleted_at = now(), updated_at = now(), body = '', spec = '{}'
   where owner = auth.uid() and source_id = p_source_id and deleted_at is null
$$;

-- 拿一条：自己的不算人数；同一个人拿几次只算一次
create or replace function public.xinfa_market_take(p_id uuid)
returns void
language plpgsql security definer set search_path = '' as $$
declare
  me uuid := auth.uid();
  n int;
begin
  if me is null then raise exception 'not_logged_in'; end if;
  insert into public.xinfa_market_takes (market_id, user_id)
  select m.id, me from public.xinfa_market m
   where m.id = p_id and m.owner <> me and m.deleted_at is null and not m.hidden
  on conflict do nothing;
  get diagnostics n = row_count;
  if n > 0 then
    update public.xinfa_market set takes = takes + 1 where id = p_id;
  end if;
end;
$$;

create or replace function public.xinfa_market_report(p_id uuid)
returns void
language sql security definer set search_path = '' as $$
  insert into public.xinfa_market_reports (market_id, user_id)
  select m.id, auth.uid() from public.xinfa_market m
   where m.id = p_id and auth.uid() is not null and m.deleted_at is null
  on conflict do nothing
$$;

revoke execute on function
  public.xinfa_market_list(text, text, text, int, int), public.xinfa_market_get(uuid), public.xinfa_market_mine(),
  public.xinfa_market_publish(text, text, text, text[]), public.xinfa_market_unpublish(text),
  public.xinfa_market_take(uuid), public.xinfa_market_report(uuid)
  from public, anon;
grant execute on function
  public.xinfa_market_list(text, text, text, int, int), public.xinfa_market_get(uuid), public.xinfa_market_mine(),
  public.xinfa_market_publish(text, text, text, text[]), public.xinfa_market_unpublish(text),
  public.xinfa_market_take(uuid), public.xinfa_market_report(uuid)
  to authenticated;
