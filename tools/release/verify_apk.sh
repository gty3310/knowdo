#!/bin/bash
# usage: verify_apk.sh <apk> <expected_short> <vn> <vc>   (no pipes into head; pipefail-safe)
set -uo pipefail
APK=$1; SHORT=$2; VN=$3; VC=$4
AAPT=~/workspace/tools/android-sdk/build-tools/34.0.0/aapt2
$AAPT dump badging "$APK" > /tmp/badging.txt 2>&1
BADGE=$(head -1 /tmp/badging.txt)
SIZE=$(stat -c%s "$APK")
MD5=$(md5sum "$APK" | cut -d' ' -f1)
rm -rf /tmp/dexchk && mkdir -p /tmp/dexchk
unzip -o -q "$APK" 'classes*.dex' -d /tmp/dexchk
DEXHIT=NONE
for f in /tmp/dexchk/classes*.dex; do
  if strings "$f" | grep -x "$SHORT" > /dev/null; then DEXHIT=$SHORT; fi
done
echo "VN=$VN VC_EXPECT=$VC EXPECT_SHORT=$SHORT"
echo "BADGING: $BADGE"
# Firebase Crashlytics 配置检查：确认发版机已放好 app/google-services.json（缺时不阻断但明确告警，防静默失效）
if $AAPT dump resources "$APK" 2>/dev/null | grep -q "string/google_app_id"; then
  CRASHLYTICS_CONFIG=PRESENT
else
  CRASHLYTICS_CONFIG=MISSING
fi
echo "SIZE=$SIZE MD5=$MD5 DEX_SHORT_HIT=$DEXHIT CRASHLYTICS_CONFIG=$CRASHLYTICS_CONFIG"
# 发布硬检查（2026-11-05 起）：包里必须带更新令牌，否则自更新与模型下载双双失效，不许发布
python3 "$(dirname "$0")/check_update_token.py" "$APK" || { echo "VERIFY=FAIL 更新令牌不在包里，禁止发布"; exit 1; }
echo "VERIFY=PASS"
