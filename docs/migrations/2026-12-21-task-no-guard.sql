-- 任务级开关「不需要监测分神」（issue #27）：勾选的任务计时中不跑分神
-- 监测（仅保留本地黄图底线）。未应用到线上库：须 Ti 确认后再执行
-- （草案入仓时 Supabase 组织 egress 402 限流中，DDL 通道未走）。
-- 客户端已按「列先探测再写入」处理：列不存在时字段只存本机，同步合并
-- 保全；列上线后首轮同步自动回填本地已勾选任务（只 PATCH 本列）。
ALTER TABLE public.tasks ADD COLUMN IF NOT EXISTS no_guard boolean NOT NULL DEFAULT false;
