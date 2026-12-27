#!/usr/bin/env python3
"""Publish one KnowDo version to Gitee knowdo-resources: release + ~5MiB shard
attachments + update/update.json manifest, with per-shard retry and read-back
verification (manifest fields + one shard re-downloaded and md5-checked).
Usage: gitee_publish.py <vn> <vc> <apk_path> <notes>
Prints progress lines and a final JSON summary."""
import base64, hashlib, json, os, sys, time, urllib.request, urllib.error, urllib.parse

sys.path.insert(0, "/opt/muse/skills/custom-connector-setup/bin")
from dynamic_credentials import url_with_surrogate_query_param

CRED = "custom.gitee"; BASE = "https://gitee.com/api/v5"
OWNER, REPO = "gty3310", "knowdo-resources"
SHARD = 5242880
WORK = os.path.expanduser("~/workspace/knowdo-release")

def auth(url):
    return url_with_surrogate_query_param(url, CRED, allowed_hosts=["gitee.com"])

def req_json(method, path, params=None, data=None, headers=None, timeout=120):
    url = BASE + path
    if params: url += "?" + urllib.parse.urlencode(params)
    r = urllib.request.Request(auth(url), data=data, method=method, headers=headers or {})
    with urllib.request.urlopen(r, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))

def split_apk(apk, vn):
    d = os.path.join(WORK, f"shards-{vn}")
    os.makedirs(d, exist_ok=True)
    data = open(apk, "rb").read()
    shards = []
    for i in range(0, len(data), SHARD):
        part = data[i:i+SHARD]
        name = f"knowdo-{vn}.apk.part{len(shards)+1:02d}"
        p = os.path.join(d, name)
        with open(p, "wb") as f: f.write(part)
        shards.append({"name": name, "size": len(part),
                       "md5": hashlib.md5(part).hexdigest(), "path": p})
    return data, shards

def upload_shard(rid, shard, attempts=6):
    boundary = "----knowdoBoundary7MA4YWxkZu"
    with open(shard["path"], "rb") as f: payload = f.read()
    head = (f"--{boundary}\r\nContent-Disposition: form-data; name=\"file\"; "
            f"filename=\"{shard['name']}\"\r\nContent-Type: application/octet-stream\r\n\r\n").encode()
    body = head + payload + f"\r\n--{boundary}--\r\n".encode()
    path = f"/repos/{OWNER}/{REPO}/releases/{rid}/attach_files"
    last = None
    for a in range(1, attempts + 1):
        try:
            out = req_json("POST", path, data=body,
                           headers={"Content-Type": f"multipart/form-data; boundary={boundary}"},
                           timeout=900)
            if out.get("name") == shard["name"] and out.get("size") == shard["size"]:
                print(f"  uploaded {shard['name']} (attempt {a}) size ok", flush=True)
                return True
            print(f"  upload resp mismatch {shard['name']}: {out}", flush=True)
        except Exception as e:
            last = e
            print(f"  upload {shard['name']} attempt {a} failed: {e}", flush=True)
        time.sleep(10)
    raise SystemExit(f"shard upload failed after {attempts}: {shard['name']} last={last}")

class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, req, fp, code, msg, headers, newurl):
        return None

def download_shard(rid, fid, expect_md5):
    url = auth(BASE + f"/repos/{OWNER}/{REPO}/releases/{rid}/attach_files/{fid}/download")
    opener = urllib.request.build_opener(NoRedirect)
    try:
        opener.open(urllib.request.Request(url), timeout=120)
        raise SystemExit("download endpoint did not redirect")
    except urllib.error.HTTPError as e:
        loc = e.headers.get("Location")
        if e.code not in (301, 302, 303, 307, 308) or not loc:
            raise SystemExit(f"download redirect unexpected: {e.code}")
    with urllib.request.urlopen(loc, timeout=900) as resp:
        data = resp.read()
    got = hashlib.md5(data).hexdigest()
    print(f"  re-downloaded shard size={len(data)} md5={got} expect={expect_md5} match={got==expect_md5}", flush=True)
    return got == expect_md5

def main():
    vn, vc, apk, notes = sys.argv[1], int(sys.argv[2]), sys.argv[3], sys.argv[4]
    data, shards = split_apk(apk, vn)
    apk_md5 = hashlib.md5(data).hexdigest()
    print(f"apk size={len(data)} md5={apk_md5} shards={len(shards)}", flush=True)

    rel = None
    try:
        rel = req_json("GET", f"/repos/{OWNER}/{REPO}/releases/tags/v{vn}")
    except urllib.error.HTTPError as e:
        if e.code != 404: raise
    if isinstance(rel, dict) and rel.get("id"):
        rid = rel["id"]
        print(f"release exists id={rid}", flush=True)
    else:
        rel = req_json("POST", f"/repos/{OWNER}/{REPO}/releases", data=urllib.parse.urlencode({
            "tag_name": f"v{vn}", "name": f"知行 v{vn} 更新分片",
            "body": f"知行 KnowDo v{vn} App 内自动更新分片（part01..）。由 update/update.json 清单驱动。",
            "target_commitish": "master"}).encode(),
            headers={"Content-Type": "application/x-www-form-urlencoded"})
        rid = rel["id"]
        print(f"release created id={rid}", flush=True)

    atts = req_json("GET", f"/repos/{OWNER}/{REPO}/releases/{rid}/attach_files")
    have = {a["name"]: a for a in atts}
    for sh in shards:
        a = have.get(sh["name"])
        if a and a.get("size") == sh["size"]:
            print(f"  skip {sh['name']} (already there, size ok)", flush=True)
            continue
        upload_shard(rid, sh)
    atts = req_json("GET", f"/repos/{OWNER}/{REPO}/releases/{rid}/attach_files")
    have = {a["name"]: a for a in atts}
    for sh in shards:
        a = have.get(sh["name"])
        assert a and a.get("size") == sh["size"], f"attach verify failed: {sh['name']}"
    print("all shards present with correct sizes", flush=True)

    manifest = {"versionCode": vc, "versionName": vn, "releaseTag": f"v{vn}",
                "apkSize": len(data), "apkMd5": apk_md5,
                "shards": [{"name": s["name"], "size": s["size"], "md5": s["md5"]} for s in shards],
                "notes": notes}
    cur = req_json("GET", f"/repos/{OWNER}/{REPO}/contents/update/update.json")
    content = base64.b64encode(json.dumps(manifest, ensure_ascii=False, indent=1).encode("utf-8")).decode()
    req_json("PUT", f"/repos/{OWNER}/{REPO}/contents/update/update.json",
             data=urllib.parse.urlencode({
                 "content": content, "sha": cur["sha"],
                 "message": f"update.json: v{vn} (vc{vc})", "branch": "master"}).encode(),
             headers={"Content-Type": "application/x-www-form-urlencoded"})
    back = req_json("GET", f"/repos/{OWNER}/{REPO}/contents/update/update.json")
    parsed = json.loads(base64.b64decode(back["content"]).decode("utf-8"))
    assert parsed["versionCode"] == vc and parsed["versionName"] == vn and parsed["apkMd5"] == apk_md5 \
        and len(parsed["shards"]) == len(shards), f"manifest readback mismatch: {parsed}"
    print("update.json readback ok:", parsed["versionName"], parsed["versionCode"], parsed["apkMd5"], flush=True)

    first = shards[0]
    ok = download_shard(rid, have[first["name"]]["id"], first["md5"])
    assert ok, "shard re-download md5 mismatch"
    print(json.dumps({"release_id": rid, "vn": vn, "vc": vc, "apkSize": len(data),
                      "apkMd5": apk_md5, "shards": len(shards), "manifest_ok": True,
                      "shard_redownload_md5_ok": True}, ensure_ascii=False), flush=True)

if __name__ == "__main__":
    main()
