#!/usr/bin/env python3
"""知行 KnowDo 一键发版（agent-guild #22）。顺序照 docs/PACKAGING-FOR-AGENTS.md。

用法：
  tools/release/release_all.sh --version 2.31.2 --code 186 \
      --notes notes.json --testplans testplans.json [--dry-run]

过程日志全部写进 ~/workspace/knowdo-release/logs/，stdout 只打一张结果单。
任一步失败即停（退出码 1）；修好后原样重跑，从失败那步续跑。
--dry-run 只做自检、本地 R/D 提交、构建、单测、验包，不推任何通道。

路径默认是发版机的，可用环境变量改：KNOWDO_REPO（主仓，放两个密钥文件）、
KNOWDO_WORK（发版目录）、KNOWDO_BUILD_CMD、KNOWDO_TEST_CMD、KNOWDO_VERIFY_CMD、
KNOWDO_DRIVE_CLI（默认 hatch_gws_cli）、KNOWDO_TOKEN_DOC_ID（部署文档 ID，不入库）。
"""
import argparse, contextlib, datetime, glob, hashlib, json, os, re, shlex, shutil, subprocess, sys, time, traceback
import xml.etree.ElementTree as ET

sys.dont_write_bytecode = True  # 别在仓库里留 __pycache__

HERE = os.path.dirname(os.path.abspath(__file__))
SOURCE = os.path.dirname(os.path.dirname(HERE))  # 脚本所在的仓库
REPO = os.path.expanduser(os.environ.get("KNOWDO_REPO", "~/workspace/task-timer"))
WORK = os.path.expanduser(os.environ.get("KNOWDO_WORK", "~/workspace/knowdo-release"))
DRIVE_FILE_ID = "1QSowWzwI1tRZLhPYtpwqA2GPpknPDCUc"
DRIVE_CLI = os.environ.get("KNOWDO_DRIVE_CLI", "hatch_gws_cli")
KEEP_RELEASES = 6
SECRETS = ["resources_token.txt", "supabase_public_key.txt"]
RED = ["ZhixingCalc", "DayAccount", "SelfChecks", "SemanticJudge", "HabitData", "Rollover"]
PKG = "app/src/main/java/com/ti/tasktimer"
ANCHOR = "        List<Entry> out = new ArrayList<>();\n\n"


class Fail(Exception):
    pass


def need(cond, msg):
    if not cond:
        raise Fail(msg)


class Ctx:
    def __init__(self, a):
        self.a = a
        self.vn, self.vc, self.dry = a.version, a.code, a.dry_run
        tag = "-dry" if self.dry else ""
        self.wt = os.path.join(WORK, f"wt-{self.vn}{tag}")
        self.logdir = os.path.join(WORK, "logs", f"{self.vn}{tag}-{time.strftime('%Y%m%d-%H%M%S')}")
        self.state_path = os.path.join(WORK, "state", f"{self.vn}.json")
        self.apk = os.path.join(WORK, "apks", f"knowdo-{self.vn}{tag}.apk")
        self.st = {}
        if not self.dry and os.path.exists(self.state_path):
            with open(self.state_path, encoding="utf-8") as f:
                self.st = json.load(f)
        self.step = 1
        self.log = None

    def save(self):
        if self.dry:
            return
        os.makedirs(os.path.dirname(self.state_path), exist_ok=True)
        with open(self.state_path + ".tmp", "w", encoding="utf-8") as f:
            json.dump(self.st, f, ensure_ascii=False, indent=1)
        os.replace(self.state_path + ".tmp", self.state_path)

    def say(self, msg):
        self.log.write(str(msg) + "\n")
        self.log.flush()

    def run(self, cmd, cwd=None, env=None, check=True):
        """跑子进程，输出进日志，返回输出文本。"""
        self.say("$ " + " ".join(shlex.quote(c) for c in cmd))
        p = subprocess.run(cmd, cwd=cwd or self.wt, env=env, text=True, errors="replace",
                           stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        self.say(p.stdout)
        if check:
            need(p.returncode == 0, f"命令失败（{p.returncode}）：{cmd[0]} {cmd[1] if len(cmd) > 1 else ''}")
        return p.stdout

    def git(self, *args, **kw):
        return self.run(["git", *args], **kw).strip()

    def path(self, rel):
        return os.path.join(self.wt, rel)

    def read(self, rel):
        with open(self.path(rel), encoding="utf-8") as f:
            return f.read()

    def write(self, rel, s):
        with open(self.path(rel), "w", encoding="utf-8") as f:
            f.write(s)


# ---------------- 输入 ----------------

def load_inputs(c):
    with open(c.a.notes, encoding="utf-8") as f:
        notes = json.load(f)
    with open(c.a.testplans, encoding="utf-8") as f:
        plans = json.load(f)

    def text(v, what):
        need(isinstance(v, str) and v.strip(), f"{what} 不能为空")
        need(all(ch == "\n" or ord(ch) >= 32 for ch in v), f"{what} 含控制字符")

    def pair(v, what):
        need(isinstance(v, dict), f"{what} 要有 zh 和 en")
        text(v.get("zh"), what + ".zh")
        text(v.get("en"), what + ".en")

    need(notes.get("groups"), "notes.groups 不能为空")
    for g in notes["groups"]:
        text(g.get("cat_zh"), "cat_zh")
        text(g.get("cat_en"), "cat_en")
        need(g.get("items"), "notes.groups[].items 不能为空")
        for it in g["items"]:
            pair(it, "items[]")
    pair(notes.get("why"), "why")
    pair(notes.get("try"), "try")
    text(notes.get("update_note"), "update_note")
    need(isinstance(plans, list) and plans, "testplans 要是非空数组")
    for it in plans:
        pair(it, "testplans[]")
        text(it.get("id"), "testplans[].id")
    need(len({p["id"] for p in plans}) == len(plans), "testplans 的 id 有重复")
    return notes, plans


def java_entry(vn, date, notes):
    q = lambda v: json.dumps(v, ensure_ascii=False)
    s = lambda zh, en: f"s({q(zh)},\n                  {q(en)})"
    var = "e" + vn.replace(".", "_")
    out = [f"        Entry {var} = new Entry({q('v' + vn)}, {q(date)});"]
    for g in notes["groups"]:
        items = ",\n                ".join(s(i["zh"], i["en"]) for i in g["items"])
        out.append(f"        {var}.add(new Group(s({q(g['cat_zh'])}, {q(g['cat_en'])}),\n                {items}));")
    out.append(f"        {var}.why = {s(notes['why']['zh'], notes['why']['en'])};")
    out.append(f"        {var}.tryIt = {s(notes['try']['zh'], notes['try']['en'])};")
    out.append(f"        out.add({var});")
    return "\n".join(out) + "\n\n"


def edit_readme(c, prev, date):
    """版本号两处＋可选的一条功能说明＋更新日志只留最近 3 版。"""
    notes, vn = c.notes, c.vn
    s = c.read("README.md")
    head = f"## Features (Android, v{prev})"
    cur = f"Current version: **v{prev}**."
    need(head in s and cur in s, f"README 里找不到 v{prev} 的版本号行")
    s = s.replace(head, f"## Features (Android, v{vn})", 1).replace(cur, f"Current version: **v{vn}**.", 1)
    if notes.get("readme_feature"):
        s = s.replace(f"Current version: **v{vn}**.\n\n", f"Current version: **v{vn}**.\n\n{notes['readme_feature'].strip()}\n", 1)
    sec = [f"### v{vn} — {date}", "", f"**Why:** {notes['why']['en']}", ""]
    for g in notes["groups"]:
        sec += [f"**{g['cat_en']}**"] + [f"- {i['en']}" for i in g["items"]] + [""]
    start = s.find("\n## Changelog\n")
    end = s.find("\n## ", start + 5)
    need(start >= 0 and end > start, "README 里找不到 Changelog 一节")
    body = s[start:end]
    parts = re.split(r"(?m)^(?=### v)", body)
    need(len(parts) > 1, "README 的 Changelog 一节没有版本小节")
    keep = ["\n".join(sec) + "\n"] + [p.rstrip() + "\n\n" for p in parts[1:3]]
    c.write("README.md", s[:start] + parts[0] + "".join(keep).rstrip() + "\n" + s[end:])


# ---------------- 第 1 步：自检 ----------------

def fragments(root):
    skip = {"README.md", "template.md.jinja", "+release.release.md"}
    return [f for f in glob.glob(os.path.join(root, "changelog.d", "*.md")) if os.path.basename(f) not in skip]


def preflight(c):
    a = c.a
    need(re.fullmatch(r"\d+\.\d+\.\d+", c.vn), "--version 要是 X.Y.Z")
    c.notes, c.plans = load_inputs(c)
    fp = hashlib.sha256(json.dumps([c.vc, c.notes, c.plans], sort_keys=True).encode()).hexdigest()
    need(c.st.get("fingerprint", fp) == fp, "版本号或输入文件和上次中断时不一样；确认后加 --restart")
    need(shutil.which("towncrier"), "没装 towncrier（pip install towncrier）")
    for name in SECRETS:
        need(os.path.isfile(os.path.join(REPO, name)), f"缺构建期文件 {os.path.join(REPO, name)}")
    if not c.dry:
        need(os.environ.get("KNOWDO_TOKEN_DOC_ID"), "缺环境变量 KNOWDO_TOKEN_DOC_ID")
        need(shutil.which(DRIVE_CLI), f"找不到 {DRIVE_CLI}")
    c.git("fetch", "--tags", "origin", "main", cwd=SOURCE)
    ver = lambda v: tuple(int(x) for x in v.split("."))
    tags = c.git("tag", "--list", "v*", "--merged", "origin/main", "--sort=-v:refname", cwd=SOURCE).split()
    tags = [t for t in tags if re.fullmatch(r"v\d+\.\d+\.\d+", t)]
    if c.st.get("R"):
        # 续跑旧版会把 update.json 和更新信号改回旧版号
        need(not tags or ver(tags[0][1:]) <= ver(c.vn), f"main 上已有更新的版本 {tags[0] if tags else ''}，不能再续跑 v{c.vn}")
        return fp
    need(tags, "origin/main 上找不到版本标签")
    prev = tags[0]
    need(ver(c.vn) > ver(prev[1:]), f"版本 {c.vn} 不比 {prev} 新")
    need(not c.git("tag", "--list", "v" + c.vn, cwd=SOURCE), f"标签 v{c.vn} 已存在")
    gradle = c.git("show", "origin/main:app/build.gradle", cwd=SOURCE)
    cur = int(re.search(r"versionCode (\d+)", gradle).group(1))
    need(c.vc == cur + 1, f"--code 应该是 {cur + 1}")
    allowed = set(filter(None, (a.allow_redline or "").split(",")))
    changed = []
    for name in RED:
        rel = f"{PKG}/{name}.java"
        c.git("cat-file", "-e", f"origin/main:{rel}", cwd=SOURCE)
        if c.git("diff", "--name-only", prev, "origin/main", "--", rel, cwd=SOURCE):
            changed.append(name)
    bad = [n for n in changed if n not in allowed]
    need(not bad, f"红线文件相对 {prev} 有改动：{', '.join(bad)}（用户亲自批准过才加 --allow-redline）")
    c.st.update(prev=prev[1:], redline=changed)
    return fp


def worktree(c):
    if os.path.isdir(c.wt):
        c.git("worktree", "remove", "--force", c.wt, cwd=SOURCE)
    c.git("worktree", "prune", cwd=SOURCE)
    base = c.st.get("D") or c.st.get("R") or "origin/main"
    c.git("worktree", "add", "--detach", c.wt, base, cwd=SOURCE)
    for name in SECRETS:
        shutil.copy2(os.path.join(REPO, name), c.path(name))


# ---------------- 第 2、3 步：R 提交、构建、单测、验包 ----------------

def release_commit(c):
    if c.st.get("R"):
        return
    need(fragments(c.wt), "changelog.d/ 里没有本版的记录，先写好合进 main")
    gradle = c.read("app/build.gradle")
    gradle = re.sub(r"versionCode \d+", f"versionCode {c.vc}", gradle, count=1)
    gradle = re.sub(r"versionName '[0-9.]+'", f"versionName '{c.vn}'", gradle, count=1)
    c.write("app/build.gradle", gradle)
    cl = f"{PKG}/Changelog.java"
    java = c.read(cl)
    need(ANCHOR in java, "Changelog.java 里找不到插入位置")
    c.write(cl, java.replace(ANCHOR, ANCHOR + java_entry(c.vn, c.st["date"], c.notes), 1))
    c.git("add", "app/build.gradle", cl)
    c.git("commit", "-m", f"release: v{c.vn}")
    c.st["R"] = c.git("rev-parse", "--short", "HEAD")
    c.save()


def count_tests(c):
    total = bad = 0
    for f in glob.glob(c.path("app/build/test-results/testReleaseUnitTest/*.xml")):
        r = ET.parse(f).getroot()
        total += int(r.get("tests", 0))
        bad += int(r.get("failures", 0)) + int(r.get("errors", 0))
    return total, bad


def build_and_verify(c):
    if c.st.get("md5") and os.path.isfile(c.apk) and md5(c.apk) == c.st["md5"]:
        return
    # 一旦开始往外传，就只能用原来那个包：重新构建出的字节不同，会和已传的分片混在一起
    need(not c.st.get("uploading"), f"原包 {c.apk} 丢了或被改过；把它找回来再续跑")
    c.git("checkout", "--detach", c.st["R"])
    env = dict(os.environ)
    env.setdefault("JAVA_HOME", os.path.expanduser("~/workspace/tools/jdk17"))
    env.setdefault("GRADLE_USER_HOME", os.path.expanduser("~/workspace/tools/gradle-home"))
    c.run(shlex.split(os.environ.get("KNOWDO_BUILD_CMD", "bash build-gradle.sh")), env=env)
    built = c.path("app/build/outputs/apk/release/app-release.apk")
    need(os.path.isfile(built), "构建完没有 APK")

    trust = os.path.expanduser("~/workspace/tools/muse-truststore.p12")
    if os.path.isfile(trust):
        env["GRADLE_OPTS"] = (env.get("GRADLE_OPTS", "") + f" -Djavax.net.ssl.trustStore={trust}"
                              " -Djavax.net.ssl.trustStorePassword=changeit")
    default = os.path.expanduser("~/workspace/tools/gradle-8.7/bin/gradle") + \
        " :app:testReleaseUnitTest --no-daemon --console=plain"
    c.run(shlex.split(os.environ.get("KNOWDO_TEST_CMD", default)), env=env)
    total, bad = count_tests(c)
    need(total > 0 and bad == 0, f"单测 {total} 条、失败 {bad} 条")

    os.makedirs(os.path.dirname(c.apk), exist_ok=True)
    shutil.copy2(built, c.apk)
    verify = shlex.split(os.environ.get("KNOWDO_VERIFY_CMD", f"bash {shlex.quote(c.path('tools/release/verify_apk.sh'))}"))
    out = c.run(verify + [c.apk, c.st["R"], c.vn, str(c.vc)])
    need("VERIFY=PASS" in out, "验包没过")
    need(f"versionCode='{c.vc}'" in out and f"versionName='{c.vn}'" in out, "包里的版本号不对")
    need(f"DEX_SHORT_HIT={c.st['R']}" in out, "包里的提交短号对不上")
    c.st.update(md5=md5(c.apk), size=os.path.getsize(c.apk), tests=total)
    c.save()


def md5(path):
    with open(path, "rb") as f:
        return hashlib.md5(f.read()).hexdigest()


# ---------------- 第 4 步：D 提交、标签、推送 ----------------

def docs_commit(c):
    if c.st.get("D"):
        return
    c.git("checkout", "--detach", c.st["R"])
    c.git("reset", "--hard", c.st["R"])
    r, prev = c.st["R"], c.st["prev"]
    c.write("changelog.d/+release.release.md",
            f"`{r}`（本版 APK 的构建提交，应用内版本行短号与之一致）· "
            f"[v{prev}...v{c.vn} 比较](https://github.com/gty3310/knowdo/compare/v{prev}...v{c.vn})\n")
    c.run(["towncrier", "build", "--version", c.vn, "--date", f"{c.st['date']}（versionCode {c.vc}）", "--yes"])
    edit_readme(c, prev, c.st["date"])
    c.git("add", "CHANGELOG.md", "README.md")
    c.git("commit", "-m", f"docs: CHANGELOG + README for v{c.vn}")
    c.st["D"] = c.git("rev-parse", "--short", "HEAD")
    c.save()


def push_github(c):
    docs_commit(c)
    if c.dry:
        return
    tag, r, d = "v" + c.vn, c.st["R"], c.st["D"]
    if not c.git("tag", "--list", tag):
        c.git("tag", "-a", tag, r, "-m", tag)
    need(c.git("rev-list", "-n1", "--abbrev-commit", tag) == r, f"本地标签 {tag} 指向别的提交")
    if not c.st.get("pushed"):
        # 不加 --force：main 被别人推进过就在这里停下
        try:
            c.git("push", "--atomic", "origin", f"{d}:refs/heads/main", f"refs/tags/{tag}")
        except Fail:
            raise Fail("推送被拒，远端没动；如果是 main 被推进过，加 --restart 重来")
    refs = c.git("ls-remote", "origin", "refs/heads/main", f"refs/tags/{tag}^{{}}")
    got = dict(reversed(line.split("\t")) for line in refs.splitlines())
    need(got.get(f"refs/tags/{tag}^{{}}", "").startswith(r), "远端标签回读不对")
    if not c.st.get("pushed"):
        need(got.get("refs/heads/main", "").startswith(d), "远端 main 回读不对")
        c.st["pushed"] = True
        c.save()


# ---------------- 第 5 步：Drive ----------------

def drive_info(c):
    out = c.run([DRIVE_CLI, "drive", "files", "get", "--params",
                 json.dumps({"fileId": DRIVE_FILE_ID, "fields": "name,size,md5Checksum"}),
                 "--format", "json"])
    m = re.search(r"\{.*\}", out, re.S)
    need(m, "Drive 回读没有结果")
    return json.loads(m.group(0))


def drive(c):
    def same(i):
        return i.get("md5Checksum") == c.st["md5"] and int(i.get("size", 0)) == c.st["size"]

    c.st["uploading"] = True
    c.save()
    info = drive_info(c)
    if not same(info):
        # 换不上时：按平时的办法把这个包换进固定文件，再原样重跑，本步回读一致就过
        c.run([DRIVE_CLI, "drive", "files", "update", "--params", json.dumps({"fileId": DRIVE_FILE_ID}),
               "--upload", c.apk], cwd=os.path.dirname(c.apk))
        info = drive_info(c)
    need(same(info), f"Drive 回读和本地包不一致（本地包 {c.apk}）")
    c.st["drive"] = info.get("name", "")
    c.save()


# ---------------- 第 6 步：Gitee ----------------

def gitee_module():
    sys.path.insert(0, HERE)
    import gitee_publish
    return gitee_publish


def prune_gitee(c, g):
    """只删形如 vX.Y.Z 的旧版 release，留最新 6 个。"""
    def listing():
        out, page = [], 1
        while True:
            chunk = g.req_json("GET", f"/repos/{g.OWNER}/{g.REPO}/releases", params={"per_page": 100, "page": page})
            out += chunk
            if len(chunk) < 100:
                break
            page += 1
        rels = [r for r in out if re.fullmatch(r"v\d+\.\d+\.\d+", r.get("tag_name", ""))]
        return sorted(rels, key=lambda r: tuple(int(x) for x in r["tag_name"][1:].split(".")), reverse=True)

    old = [r for r in listing()[KEEP_RELEASES:] if r["tag_name"] != "v" + c.vn]
    for r in old:
        url = g.BASE + f"/repos/{g.OWNER}/{g.REPO}/releases/{r['id']}"
        req = g.urllib.request.Request(g.auth(url), method="DELETE")
        g.urllib.request.urlopen(req, timeout=120).close()
        c.say(f"deleted release {r['tag_name']} id={r['id']}")
    left = {r["id"] for r in listing()}
    need(not any(r["id"] in left for r in old), "旧版清理后回读还在")
    return len(old)


def gitee(c):
    if c.st.get("gitee") is None:
        out = c.run([sys.executable, c.path("tools/release/gitee_publish.py"), c.vn, str(c.vc), c.apk,
                     c.notes["update_note"]])
        summary = [x for x in out.splitlines() if x.startswith('{"release_id"')]
        need(summary, "Gitee 脚本没给出结果")
        final = json.loads(summary[-1])
        need(final.get("manifest_ok") and final.get("shard_redownload_md5_ok") and final.get("apkMd5") == c.st["md5"],
             "Gitee 回读不对")
        c.st["gitee"] = final["release_id"]
        c.save()
    c.st["pruned"] = 0 if c.a.no_prune else prune_gitee(c, gitee_module())


# ---------------- 第 7 步：Supabase ----------------

def supabase_module():
    sys.path.insert(0, HERE)
    import signal_release
    return signal_release


def supabase(c):
    # signal_release 里的函数会往 stdout 打字，收进日志
    with contextlib.redirect_stdout(c.log):
        _supabase(c)


def _supabase(c):
    sb = supabase_module()
    pat = sb.get_pat()
    head = {"Authorization": f"Bearer {pat}", "Content-Type": "application/json"}
    url = f"https://api.supabase.com/v1/projects/{sb.REF}/database/query"

    def sql(q):
        status, res = sb.http("POST", url, head, {"query": q})
        c.say(f"supabase {status} {str(res)[:300]}")
        need(status in (200, 201), f"Supabase 返回 {status}")
        return res

    # 每条带上版本名：App 里翻以前版本的清单时用它显示「2.32.0」这样的名字
    body = json.dumps([dict(p, ver=c.vn) for p in c.plans], ensure_ascii=False)
    q = "$knowdo_" + hashlib.md5(body.encode()).hexdigest()[:8] + "$"
    sql(f"INSERT INTO public.test_plans (version_code, items) VALUES ({c.vc}, {q}{body}{q}::jsonb) "
        "ON CONFLICT (version_code) DO UPDATE SET items = EXCLUDED.items, updated_at = now()")
    n = sql(f"SELECT jsonb_array_length(items) AS n FROM public.test_plans WHERE version_code = {c.vc}")
    need(n and n[0].get("n") == len(c.plans), "test_plans 回读条数不对")
    # 信号一定排在 Gitee update.json 回读之后（第 6 步已过）
    c.run([sys.executable, c.path("tools/release/signal_release.py"), str(c.vc), c.vn])


# ---------------- 第 8 步：回帖 ----------------

def notice(c):
    s = c.st
    text = (f"v{c.vn}（versionCode {c.vc}）已发版：包 {s.get('size')} 字节，md5 `{s.get('md5')}`，"
            f"R `{s['R']}`。四个通道回读通过，单测 {s.get('tests')} 条通过；模拟器和真机未跑。\n\n"
            + "\n".join(f"{i + 1}. {p['zh']}" for i, p in enumerate(c.plans))
            + "\n\n---\n_由 release_all.sh 生成_\n")
    path = os.path.join(c.logdir, "notice.md")
    with open(path, "w", encoding="utf-8") as f:
        f.write(text)
    targets = [t for t in (c.a.comment_on or "").split(",") if t.strip()]
    if not targets:
        return "没指定（文本在 notice.md）"
    done = c.st.setdefault("commented", [])
    for t in targets:
        if t not in done:
            need(shutil.which("gh"), f"没有 gh，回帖文本在 {path}")
            c.run(["gh", "api", f"repos/gty3310/knowdo/issues/{int(t)}/comments", "-F", f"body=@{path}", "--silent"])
            done.append(t)
            c.save()
    return "#" + " #".join(done)


# ---------------- 总控 ----------------

STEPS = ["自检", "R 提交", "构建/单测/验包", "GitHub", "Drive", "Gitee", "Supabase", "回帖"]


def sheet(c, status, started, extra=()):
    s = c.st
    lines = [f"知行 v{c.vn} (vc{c.vc}) {status}"]
    if s.get("md5"):
        lines.append(f"APK {s['size']} 字节 md5 {s['md5']}")
    if s.get("R"):
        lines.append(f"R {s['R']} · D {s.get('D', '-')}" + (f" · tag v{c.vn} 回读 OK" if s.get("pushed") else ""))
    if s.get("tests"):
        lines.append(f"单测 {s['tests']} 过 · 红线 diff={','.join(s.get('redline', [])) or 0}（对 v{s.get('prev')}）")
    lines += list(extra)
    lines.append(f"耗时 {int(time.time() - started)} 秒 · 日志 {c.logdir}")
    return "\n".join(lines[:15])


def main(argv=None):
    p = argparse.ArgumentParser(description="知行一键发版")
    p.add_argument("--version", required=True)
    p.add_argument("--code", type=int, required=True)
    p.add_argument("--notes", required=True)
    p.add_argument("--testplans", required=True)
    p.add_argument("--date", help="默认取 Asia/Shanghai 今天")
    p.add_argument("--comment-on", help="要回帖的 knowdo PR/issue 号，逗号分隔")
    p.add_argument("--allow-redline", help="用户亲自批准改过的红线类名，逗号分隔")
    p.add_argument("--no-prune", action="store_true", help="不清理 Gitee 旧版")
    p.add_argument("--dry-run", action="store_true")
    p.add_argument("--restart", action="store_true", help="丢掉上次中断的进度（只在还没推送时）")
    a = p.parse_args(argv)
    a.notes, a.testplans = os.path.abspath(a.notes), os.path.abspath(a.testplans)
    c = Ctx(a)
    started = time.time()
    os.makedirs(c.logdir, exist_ok=True)
    c.log = open(os.path.join(c.logdir, "release.log"), "w", encoding="utf-8")
    results, done = [], False
    try:
        if c.st.get("done"):
            print(f"知行 v{c.vn} 已经发完版，什么都没做（进度文件 {c.state_path}）")
            done = True
            return 0
        if a.restart and c.st:
            need(not c.st.get("pushed"), "已经推到 GitHub，不能 --restart")
            if c.git("tag", "--list", "v" + c.vn, cwd=SOURCE):
                c.git("tag", "-d", "v" + c.vn, cwd=SOURCE)
            c.st = {}
        fp = preflight(c)
        c.st["fingerprint"] = fp
        if a.date or not c.st.get("date"):
            need(not (a.date and c.st.get("R") and a.date != c.st.get("date")), "R 提交后不能改 --date")
            from zoneinfo import ZoneInfo
            c.st["date"] = a.date or datetime.datetime.now(ZoneInfo("Asia/Shanghai")).strftime("%Y-%m-%d")
        c.save()
        c.step = 2
        worktree(c)
        release_commit(c)
        c.step = 3
        build_and_verify(c)
        c.step = 4
        push_github(c)
        if c.dry:
            results = ["演练：没推 GitHub / Drive / Gitee / Supabase，没回帖"]
        else:
            c.step = 5
            drive(c)
            results.append(f"Drive 回读 OK {c.st['drive']}")
            c.step = 6
            gitee(c)
            results.append(f"Gitee release {c.st['gitee']} 回读 OK · 清理旧版 {c.st['pruned']} 个")
            c.step = 7
            supabase(c)
            results.append(f"Supabase test_plans {len(c.plans)} 条 · 信号 {c.vc}/{c.vn} 回读 OK")
            c.step = 8
            results.append("回帖 " + notice(c))
        results.append("模拟器/真机：未跑")
        done = True
        c.st["done"] = True
        c.save()
        print(sheet(c, "DRY-RUN 通过" if c.dry else "发版完成", started, results))
        return 0
    except (Exception, SystemExit) as e:  # 任何失败都只打结果单
        c.say(traceback.format_exc())
        why = str(e) if isinstance(e, Fail) else f"{type(e).__name__}: {e}"
        hint = "修好后原样重跑即可续跑" if not c.dry else "修好后重跑"
        print(sheet(c, f"失败在第 {c.step} 步（{STEPS[c.step - 1]}）", started,
                    results + [f"原因：{' '.join(why.split())[:200]}", hint]))
        return 1
    finally:
        # 工作树里有密钥副本：成功或演练结束就删；正式发版中断时留着续跑
        if os.path.isdir(c.wt):
            for name in SECRETS:
                if os.path.exists(c.path(name)):
                    os.remove(c.path(name))
            if done or c.dry:
                subprocess.run(["git", "worktree", "remove", "--force", c.wt], cwd=SOURCE, capture_output=True)
        c.log.close()


if __name__ == "__main__":
    sys.exit(main())
