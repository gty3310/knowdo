// 知行 KnowDo · 心法「上网」积木的云端函数（XINFA-BLOCKS 6.4、B7）。
// 手机不直接访问网页：查资料和读网页走 Exa，查天气走 Open-Meteo。
//
// 契约：
// - 只给登录用户：拿调用者的令牌向 Auth 问是谁，问不出就 401。
// - 入参 JSON: { kind: "search" | "page" | "weather", q: string }
// - 出参 200: { ok: true, text }；做不了: { ok: false, reason }。
// - 次数上限（24 小时滚动）：每人 USER_CAP 次、所有人合计 TOTAL_CAP 次；记数表写不进就不查。
// - 记数表只记谁、哪一类、什么时候，不记查了什么。
// - EXA_API_KEY 只在 Supabase secrets 里，不进仓库、不进 APK。

export const USER_CAP = 30;
export const TOTAL_CAP = 300;
const Q_MAX = { search: 100, page: 200, weather: 30 } as const;
const TEXT_MAX = 1500;

export type Env = { supabaseUrl: string; anonKey: string; serviceKey: string; exaKey: string };
type Kind = keyof typeof Q_MAX;
type Out = { status: number; body: Record<string, unknown> };

const fail = (status: number, reason: string): Out => ({ status, body: { ok: false, reason } });

async function userId(env: Env, auth: string, f: typeof fetch): Promise<string | null> {
  if (!/^Bearer\s+\S+$/i.test(auth)) return null;
  const r = await f(`${env.supabaseUrl}/auth/v1/user`, { headers: { apikey: env.anonKey, Authorization: auth } });
  if (!r.ok) return null;
  const u = await r.json();
  return typeof u?.id === "string" && u.id ? u.id : null;
}

/** 先记一笔再数：同时来的几次都算得上。超了回原因；表读写不了也回原因（不查）。 */
async function admit(env: Env, uid: string, kind: Kind, f: typeof fetch, now: number): Promise<string | null> {
  const headers = { apikey: env.serviceKey, Authorization: `Bearer ${env.serviceKey}` };
  const table = `${env.supabaseUrl}/rest/v1/web_lookup_log`;
  const put = await f(table, {
    method: "POST",
    headers: { ...headers, "Content-Type": "application/json", Prefer: "return=minimal" },
    body: JSON.stringify({ user_id: uid, kind }),
  });
  if (!put.ok) return "log_unavailable";
  const since = encodeURIComponent(new Date(now - 24 * 3600_000).toISOString());
  const count = async (filter: string): Promise<number | null> => {
    const r = await f(`${table}?select=user_id&created_at=gte.${since}${filter}`, {
      method: "HEAD",
      headers: { ...headers, Prefer: "count=exact" },
    });
    const n = Number(r.headers.get("content-range")?.split("/")[1]);
    return r.ok && Number.isFinite(n) ? n : null;
  };
  const mine = await count(`&user_id=eq.${encodeURIComponent(uid)}`);
  const all = await count("");
  if (mine === null || all === null) return "log_unavailable";
  if (mine > USER_CAP) return "daily_cap";
  if (all > TOTAL_CAP) return "total_cap";
  return null;
}

const clip = (s: unknown, n: number): string => String(s ?? "").replace(/\s+/g, " ").trim().slice(0, n);

async function exa(env: Env, path: string, body: unknown, f: typeof fetch): Promise<any[] | null> {
  const r = await f(`https://api.exa.ai/${path}`, {
    method: "POST",
    headers: { "x-api-key": env.exaKey, "Content-Type": "application/json" },
    body: JSON.stringify(body),
  });
  if (!r.ok) return null;
  const j = await r.json();
  return Array.isArray(j?.results) ? j.results : null;
}

async function search(env: Env, q: string, f: typeof fetch): Promise<string | null> {
  const results = await exa(env, "search", {
    query: q,
    numResults: 3,
    contents: { highlights: { maxCharacters: 300 } },
  }, f);
  if (!results) return null;
  return results
    .map((x) => `${clip(x.title, 80)}\n${clip((x.highlights ?? []).join(" "), 300)}\n${clip(x.url, 200)}`)
    .join("\n\n");
}

async function page(env: Env, url: string, f: typeof fetch): Promise<string | null> {
  const results = await exa(env, "contents", { urls: [url], text: { maxCharacters: TEXT_MAX } }, f);
  if (!results) return null;
  const x = results[0];
  return x ? `${clip(x.title, 80)}\n${clip(x.text, TEXT_MAX)}` : "";
}

const SKY: [number[], string][] = [
  [[0], "晴"], [[1, 2], "多云"], [[3], "阴"], [[45, 48], "有雾"], [[51, 53, 55, 56, 57], "毛毛雨"],
  [[61, 63, 65, 66, 67, 80, 81, 82], "有雨"], [[71, 73, 75, 77, 85, 86], "有雪"], [[95, 96, 99], "雷雨"],
];

async function weather(city: string, f: typeof fetch): Promise<string | null> {
  const g = await f(
    `https://geocoding-api.open-meteo.com/v1/search?count=1&language=zh&name=${encodeURIComponent(city)}`,
  );
  if (!g.ok) return null;
  const place = (await g.json())?.results?.[0];
  if (!place) return "";
  const r = await f(
    `https://api.open-meteo.com/v1/forecast?latitude=${place.latitude}&longitude=${place.longitude}` +
      "&current=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min," +
      "precipitation_probability_max&forecast_days=1&timezone=auto",
  );
  if (!r.ok) return null;
  const j = await r.json();
  const sky = SKY.find(([codes]) => codes.includes(j?.current?.weather_code))?.[1] ?? "";
  return `${place.name}现在${sky} ${Math.round(j.current.temperature_2m)}°C，今天 ` +
    `${Math.round(j.daily.temperature_2m_min[0])}～${Math.round(j.daily.temperature_2m_max[0])}°C，` +
    `降水概率 ${j.daily.precipitation_probability_max[0] ?? 0}%`;
}

export async function handle(
  env: Env, auth: string, input: unknown, f: typeof fetch = fetch, now = Date.now(),
): Promise<Out> {
  const uid = await userId(env, auth, f);
  if (!uid) return fail(401, "unauthorized");
  const { kind, q } = (input ?? {}) as { kind?: unknown; q?: unknown };
  if (kind !== "search" && kind !== "page" && kind !== "weather") return fail(400, "bad_kind");
  const ask = typeof q === "string" ? q.trim() : "";
  if (!ask || ask.length > Q_MAX[kind]) return fail(400, "bad_query");
  if (kind === "page" && !/^https?:\/\/\S+$/i.test(ask)) return fail(400, "bad_query");
  if (kind !== "weather" && !env.exaKey) return fail(500, "not_configured");
  const why = await admit(env, uid, kind, f, now);
  if (why) return fail(why === "log_unavailable" ? 500 : 429, why);
  const text = kind === "search"
    ? await search(env, ask, f)
    : kind === "page"
    ? await page(env, ask, f)
    : await weather(ask, f);
  if (text === null) return fail(502, "upstream");
  return { status: 200, body: { ok: true, text: text.slice(0, TEXT_MAX) } };
}
