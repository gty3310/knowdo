// 知行 KnowDo · 心法「打给我」积木的云端函数：给手机签一个临时的 ElevenLabs 通话地址。
//
// 契约：
// - 只给作者本人的账号：拿调用者的令牌向 Auth 问是谁，账号编号对不上 OWNER_SHA256 就 403。
//   通话花的是配置密匙那个人的钱。软件里注册是开着的，所以不能「登录了就给」。
//   本仓库公开，这里只放账号编号的摘要；作者换账号时改这一行。
// - 入参 JSON: { lang: "zh" | "en" }
// - 出参 200: { ok: true, url }（wss 临时地址，15 分钟内用来开一通）；做不了: { ok: false, reason }。
// - 第一次用时在 ElevenLabs 账号里建一个助手 knowdo-call-<lang>，以后复用（声音等可以在它网页上改）。
//   硬上限写在助手上，由 ElevenLabs 那边执行：单通最长 10 分钟、一天最多 10 通、不许超并发加价。
// - ELEVENLABS_API_KEY 只在 Supabase secrets 里，不进仓库、不进 APK。

export const MAX_SECONDS = 600;
export const DAILY_LIMIT = 10;
export const OWNER_SHA256 = "1c8e27ac15fca79dabcc77b7073e0847ec20c7d8f25617cee80b0285279b4a02";
const API = "https://api.elevenlabs.io/v1/convai";

export type Env = { supabaseUrl: string; anonKey: string; apiKey: string; owner: string };
type Out = { status: number; body: Record<string, unknown> };
type Lang = "zh" | "en";

const fail = (status: number, reason: string): Out => ({ status, body: { ok: false, reason } });

async function userId(env: Env, auth: string, f: typeof fetch): Promise<string | null> {
  if (!/^Bearer\s+\S+$/i.test(auth)) return null;
  const r = await f(`${env.supabaseUrl}/auth/v1/user`, { headers: { apikey: env.anonKey, Authorization: auth } });
  if (!r.ok) return null;
  const u = await r.json();
  return typeof u?.id === "string" && u.id ? u.id : null;
}

export async function sha256(s: string): Promise<string> {
  const d = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(s));
  return [...new Uint8Array(d)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

export function agentConfig(lang: Lang) {
  return {
    name: `knowdo-call-${lang}`,
    conversation_config: {
      agent: {
        language: lang,
        first_message: "{{opening}}",
        prompt: { prompt: "{{scene}}", llm: "gpt-4o-mini" },
        dynamic_variables: {
          dynamic_variable_placeholders: {
            opening: lang === "zh" ? "嗨，是我。" : "Hi, it's me.",
            scene: lang === "zh" ? "像朋友一样聊几句。" : "Chat briefly, like a friend.",
          },
        },
      },
      // 中文只能用 v2.5 的模型，英文只能用 v2 的
      tts: { model_id: lang === "zh" ? "eleven_flash_v2_5" : "eleven_flash_v2" },
      conversation: {
        max_duration_seconds: MAX_SECONDS,
        client_events: [
          "conversation_initiation_metadata", "ping", "audio", "interruption",
          "user_transcript", "agent_response",
        ],
      },
    },
    platform_settings: {
      auth: { enable_auth: true },
      call_limits: { daily_limit: DAILY_LIMIT, bursting_enabled: false },
    },
  };
}

async function agentId(env: Env, lang: Lang, f: typeof fetch): Promise<string | null> {
  const headers = { "xi-api-key": env.apiKey };
  const name = `knowdo-call-${lang}`;
  const list = await f(`${API}/agents?page_size=30&search=${name}`, { headers });
  if (!list.ok) return null;
  const found = (await list.json())?.agents?.find((a: any) => a?.name === name);
  if (found?.agent_id) return found.agent_id;
  const made = await f(`${API}/agents/create`, {
    method: "POST",
    headers: { ...headers, "Content-Type": "application/json" },
    body: JSON.stringify(agentConfig(lang)),
  });
  if (!made.ok) return null;
  const id = (await made.json())?.agent_id;
  return typeof id === "string" && id ? id : null;
}

export async function handle(env: Env, auth: string, input: unknown, f: typeof fetch = fetch): Promise<Out> {
  const uid = await userId(env, auth, f);
  if (!uid) return fail(401, "unauthorized");
  if (await sha256(uid) !== env.owner) return fail(403, "not_allowed");
  if (!env.apiKey) return fail(500, "not_configured");
  const lang: Lang = (input as { lang?: unknown } | null)?.lang === "en" ? "en" : "zh";
  const id = await agentId(env, lang, f);
  if (!id) return fail(502, "upstream_agent");
  const r = await f(`${API}/conversation/get-signed-url?agent_id=${encodeURIComponent(id)}`, {
    headers: { "xi-api-key": env.apiKey },
  });
  if (!r.ok) return fail(502, "upstream_url");
  const url = (await r.json())?.signed_url;
  if (typeof url !== "string" || !url.startsWith("wss://")) return fail(502, "upstream_url");
  return { status: 200, body: { ok: true, url } };
}
