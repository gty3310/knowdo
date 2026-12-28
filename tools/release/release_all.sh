#!/bin/bash
# 一键发版。用法和输入格式见 docs/PACKAGING-FOR-AGENTS.md「一键发版」
exec python3 "$(dirname "$0")/release_all.py" "$@"
