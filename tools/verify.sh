#!/bin/bash
# 提交前验证：和 CI（.github/workflows/android-build.yml）同一条 Gradle 命令。
# 需要 JDK 17、Gradle 8.7、Android SDK 34。三个构建期生成类缺了才写空占位，已有的不覆盖。
set -e
cd "$(dirname "$0")/.."
d=app/src/main/java/com/ti/tasktimer
stub() { [ -f "$d/$1.java" ] || printf 'package com.ti.tasktimer;\npublic final class %s { %s }\n' "$1" "$2" > "$d/$1.java"; }
stub SupaSecrets 'public static final String PUBLISHABLE_KEY = "";'
stub ResourcesSecrets 'public static final String GITEE_TOKEN = "";'
stub BuildInfo 'public static final String GIT_SHORT = "local"; public static final String VERSION_NAME = "local";'
"${GRADLE:-gradle}" :app:compileReleaseJavaWithJavac :app:testReleaseUnitTest --no-daemon --console=plain
