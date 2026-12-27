#!/usr/bin/env python3
"""发布硬检查：最终 APK 的 dex 里必须含更新令牌（Gitee 只读令牌）。

背景（2026-11-05 实证）：≤v1.68.0 的发布包在隔离构建时漏带工程根目录的
resources_token.txt，导致 App 内 ResourcesSecrets.GITEE_TOKEN 为空——
软件内自更新报「这个安装包没有配置更新源」、本地语义模型下载报「分片大小不对」，
双双失效。自 v1.69.0 起，每版发布前必须过这一关：缺令牌不许发布。

用法：python3 check_update_token.py <apk路径>
退出码 0＝令牌在包里；1＝不在（或令牌文件缺失）。不打印令牌原文。
"""
import sys
import zipfile

TOKEN_FILE = "/home/hatch/workspace/task-timer/resources_token.txt"


def main() -> int:
    if len(sys.argv) != 2:
        print("usage: check_update_token.py <apk>")
        return 1
    try:
        token = open(TOKEN_FILE).read().strip()
    except OSError as e:
        print(f"TOKEN_CHECK=FAIL token_file_unreadable: {e}")
        return 1
    if not token:
        print("TOKEN_CHECK=FAIL token_file_empty")
        return 1
    try:
        zf = zipfile.ZipFile(sys.argv[1])
    except Exception as e:
        print(f"TOKEN_CHECK=FAIL apk_unreadable: {e}")
        return 1
    needle = token.encode()
    for name in zf.namelist():
        if name.endswith(".dex") and needle in zf.read(name):
            print("TOKEN_CHECK=PASS")
            return 0
    print("TOKEN_CHECK=FAIL token_not_in_dex")
    return 1


if __name__ == "__main__":
    sys.exit(main())
