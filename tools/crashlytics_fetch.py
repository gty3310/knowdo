#!/usr/bin/env python3
"""只读查询 Firebase Crashlytics 崩溃排行与事件堆栈（供 Coding Agent 使用）。

调用官方 Firebase Crashlytics REST API (firebasecrashlytics.googleapis.com/v1alpha)。
本脚本不含任何项目 ID 或密钥；具体项目号、App ID 与凭据位置请查看私有仓库 agent-guild。

环境变量：
  FIREBASE_PROJECT_NUMBER   GCP/Firebase 项目号（纯数字）
  FIREBASE_APP_ID           Firebase Android App ID（形如 1:123456:android:abcdef）
  FIREBASE_ACCESS_TOKEN     可选；OAuth 2.0 Bearer Token（未设时尝试 google-auth 或 gcloud）
  GOOGLE_APPLICATION_CREDENTIALS  可选；只读 Service Account JSON 路径（需安装 google-auth）

示例：
  python3 tools/crashlytics_fetch.py top --limit 10
  python3 tools/crashlytics_fetch.py events --issue <ISSUE_ID> --limit 5
  python3 tools/crashlytics_fetch.py issue <ISSUE_ID>
"""

import argparse
import json
import os
import subprocess
import sys
import urllib.error
import urllib.parse
import urllib.request

BASE_URL = "https://firebasecrashlytics.googleapis.com/v1alpha"
SCOPE = "https://www.googleapis.com/auth/cloud-platform"


def get_access_token() -> str:
    env_tok = os.environ.get("FIREBASE_ACCESS_TOKEN", "").strip()
    if env_tok:
        return env_tok

    cred_path = os.environ.get("GOOGLE_APPLICATION_CREDENTIALS", "").strip()
    if cred_path:
        try:
            import google.auth
            import google.auth.transport.requests

            creds, _ = google.auth.default(scopes=[SCOPE])
            creds.refresh(google.auth.transport.requests.Request())
            if creds.token:
                return creds.token
        except ImportError:
            sys.stderr.write(
                "提示：设置了 GOOGLE_APPLICATION_CREDENTIALS，但未安装 google-auth；"
                "可运行 pip install google-auth 或改用 gcloud / FIREBASE_ACCESS_TOKEN。\n"
            )
        except Exception as e:
            sys.stderr.write(f"从 GOOGLE_APPLICATION_CREDENTIALS 获取 token 失败：{e}\n")

    try:
        out = subprocess.check_output(
            ["gcloud", "auth", "print-access-token", "--quiet"],
            stderr=subprocess.PIPE,
            text=True,
            timeout=15,
        ).strip()
        if out:
            return out
    except Exception:
        pass

    sys.stderr.write(
        "错误：无法获取 Google OAuth access token。请设置 FIREBASE_ACCESS_TOKEN、"
        "登录 gcloud，或配置 GOOGLE_APPLICATION_CREDENTIALS（只读 Service Account）。\n"
    )
    sys.exit(2)


def api_get(path: str, params: dict, token: str, project_number: str) -> dict:
    query = urllib.parse.urlencode({k: v for k, v in params.items() if v is not None})
    url = f"{BASE_URL}/{path}" + (f"?{query}" if query else "")
    req = urllib.request.Request(
        url,
        headers={
            "Authorization": f"Bearer {token}",
            "X-Goog-User-Project": project_number,
            "Accept": "application/json",
        },
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as resp:
            return json.loads(resp.read().decode("utf-8"))
    except urllib.error.HTTPError as e:
        body = e.read().decode("utf-8", errors="replace")
        sys.stderr.write(f"HTTP {e.code} 请求失败：{url}\n{body}\n")
        sys.exit(1)


def require_env(name: str, cli_val: str) -> str:
    val = (cli_val or os.environ.get(name, "")).strip()
    if not val:
        sys.stderr.write(f"缺少参数：请传命令行选项或设置环境变量 {name}\n")
        sys.exit(2)
    return val


def main() -> int:
    parser = argparse.ArgumentParser(description="只读查询 Firebase Crashlytics 数据")
    parser.add_argument("--project-number", default="", help="覆盖 FIREBASE_PROJECT_NUMBER")
    parser.add_argument("--app-id", default="", help="覆盖 FIREBASE_APP_ID")
    parser.add_argument("--json", action="store_true", dest="as_json", help="原样输出 JSON")

    sub = parser.add_subparsers(dest="cmd", required=True)

    p_top = sub.add_parser("top", help="查看崩溃问题排行（topIssues report）")
    p_top.add_argument("--limit", type=int, default=10, help="最多返回条数（默认 10）")
    p_top.add_argument("--error-type", default="", help="可选过滤：FATAL / NON_FATAL / ANR")

    p_issue = sub.add_parser("issue", help="查看单个问题详情")
    p_issue.add_argument("issue_id", help="Crashlytics issue ID")

    p_ev = sub.add_parser("events", help="查看最近崩溃事件与堆栈")
    p_ev.add_argument("--issue", default="", help="按 issue ID 过滤")
    p_ev.add_argument("--limit", type=int, default=5, help="最多返回条数（默认 5）")

    args = parser.parse_args()
    project_number = require_env("FIREBASE_PROJECT_NUMBER", args.project_number)
    app_id = require_env("FIREBASE_APP_ID", args.app_id)
    token = get_access_token()

    app_prefix = f"projects/{project_number}/apps/{app_id}"

    if args.cmd == "top":
        params = {"pageSize": str(args.limit)}
        if args.error_type:
            params["filter.issue.errorTypes"] = args.error_type
        data = api_get(f"{app_prefix}/reports/topIssues", params, token, project_number)
        if args.as_json:
            print(json.dumps(data, ensure_ascii=False, indent=2))
            return 0
        groups = data.get("groups", [])
        if not groups:
            print("暂无崩溃记录。")
            return 0
        for idx, g in enumerate(groups, 1):
            issue = g.get("issue", {})
            metrics = (g.get("metrics") or [{}])[0]
            print(
                f"{idx}. [{issue.get('errorType', '?')}] id={issue.get('id', '?')} "
                f"events={metrics.get('eventsCount', '?')} users={metrics.get('impactedUsersCount', '?')}\n"
                f"   {issue.get('title', '')} — {issue.get('subtitle', '')}"
            )
        return 0

    if args.cmd == "issue":
        data = api_get(f"{app_prefix}/issues/{args.issue_id}", {}, token, project_number)
        print(json.dumps(data, ensure_ascii=False, indent=2))
        return 0

    if args.cmd == "events":
        params = {"pageSize": str(args.limit)}
        if args.issue:
            params["filter.issue.id"] = args.issue
        data = api_get(f"{app_prefix}/events", params, token, project_number)
        if args.as_json:
            print(json.dumps(data, ensure_ascii=False, indent=2))
            return 0
        events = data.get("events", [])
        if not events:
            print("暂无匹配的崩溃事件。")
            return 0
        for idx, ev in enumerate(events, 1):
            ver = ev.get("version", {})
            dev = ev.get("device", {})
            keys = ev.get("customKeys", {})
            print(
                f"=== 事件 {idx} | time={ev.get('eventTime', '')} | "
                f"ver={ver.get('displayVersion', '')}({ver.get('buildVersion', '')}) | "
                f"dev={dev.get('model', '')} | keys={keys} ==="
            )
            for ex in ev.get("exceptions", []):
                print(f"  {ex.get('type', '')}: {ex.get('exceptionMessage', '')}")
                for fr in (ex.get("frames") or [])[:15]:
                    sym = fr.get("symbol") or fr.get("file") or ""
                    line = fr.get("line", "")
                    print(f"    at {sym}:{line}")
            logs = ev.get("logs", [])
            if logs:
                print("  最近面包屑：")
                for lg in logs[-10:]:
                    print(f"    {lg.get('logTime', '')} {lg.get('message', '')}")
        return 0

    return 0


if __name__ == "__main__":
    sys.exit(main())
