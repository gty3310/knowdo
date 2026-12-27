#!/usr/bin/env python3
"""Bump the KnowDo new-version signal row (Supabase public.app_release, id=1).

Reusable release-pipeline step (introduced with v1.45.0, part of every release
from now on): run AFTER the Gitee update.json manifest has been switched and
read back. Updates the single signal row via the Supabase Management API and
independently reads it back through PostgREST with the publishable key — the
same path the app itself reads/subscribes to.

Usage: signal_release.py <versionCode> <versionName>
Example: signal_release.py 84 1.45.0

The Management API PAT is parsed from the Drive doc 「知行部署-token」
(same established method as the other setup scripts; the token itself is
never printed). Prints before/after rows for the release record."""
import subprocess, re, json, sys, urllib.request, time, os

REF = "xkksqsxdluokehdhisau"
DOC_ID = os.environ.get("KNOWDO_TOKEN_DOC_ID", "")  # 部署文档 ID 由发版负责人带外提供，不入库

def http(method, url, headers=None, body=None, tries=4):
    last = None
    for i in range(tries):
        try:
            data = json.dumps(body).encode() if body is not None else None
            req = urllib.request.Request(url, data=data, method=method)
            for k, v in (headers or {}).items():
                req.add_header(k, v)
            with urllib.request.urlopen(req, timeout=40) as r:
                raw = r.read().decode()
                return r.status, (json.loads(raw) if raw.strip() else {})
        except urllib.error.HTTPError as e:
            return e.code, {"err": e.read().decode()[:400]}
        except Exception as e:
            last = e
            print("retry", i, type(e).__name__)
            time.sleep(2)
    return None, {"err": str(last)}

def get_pat():
    out = subprocess.run(
        ["hatch_gws_cli", "docs", "documents", "get",
         "--params", json.dumps({"documentId": DOC_ID}), "--format", "json"],
        capture_output=True, text=True)
    doc = json.loads(out.stdout)
    text = json.dumps(doc)
    m = re.search(r"sbp_[0-9a-f]{32,64}", re.sub(r"[^A-Za-z0-9_]", "", text))
    if not m:
        print("PAT_NOT_FOUND in deployment doc")
        sys.exit(1)
    return m.group(0)

def read_signal(pub):
    st, r = http("GET", f"https://{REF}.supabase.co/rest/v1/app_release?select=*",
                 {"apikey": pub, "Authorization": f"Bearer {pub}"})
    if st != 200 or not isinstance(r, list) or not r:
        print("signal readback failed:", st, str(r)[:200])
        sys.exit(1)
    return r[0]

def main():
    if len(sys.argv) != 3:
        print(__doc__)
        sys.exit(2)
    vc = int(sys.argv[1])
    vn = sys.argv[2]
    assert re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+", vn), f"bad versionName {vn!r}"
    pub = open("/home/hatch/workspace/task-timer/supabase_public_key.txt").read().strip()

    before = read_signal(pub)
    print("signal before:", before)

    pat = get_pat()
    H = {"Authorization": f"Bearer {pat}", "Content-Type": "application/json"}
    sql = (f"UPDATE public.app_release SET version_code = {vc}, "
           f"version_name = '{vn}', updated_at = now() WHERE id = 1")
    st, r = http("POST", f"https://api.supabase.com/v1/projects/{REF}/database/query",
                 H, {"query": sql})
    print("signal update via Management API:", st, str(r)[:160])
    if st not in (200, 201):
        print("SIGNAL UPDATE FAILED")
        sys.exit(1)

    after = read_signal(pub)
    print("signal after:", after)
    assert after.get("version_code") == vc and after.get("version_name") == vn, \
        f"readback mismatch: {after} vs expected vc={vc} vn={vn}"
    print(f"SIGNAL BUMPED AND READ BACK: {vn}/vc{vc}")

if __name__ == "__main__":
    main()
