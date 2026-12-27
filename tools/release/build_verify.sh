#!/bin/bash
# usage: build_verify.sh <commit> <vn> <vc>
set -euo pipefail
C=$1; VN=$2; VC=$3
cd ~/workspace/task-timer
git checkout -q "$C"
bash build-gradle.sh > ~/workspace/knowdo-release/build-$VN.log 2>&1 || { echo "BUILD FAILED $VN"; tail -20 ~/workspace/knowdo-release/build-$VN.log; exit 1; }
APK=app/build/outputs/apk/release/app-release.apk
mkdir -p ~/workspace/knowdo-release/apks
cp "$APK" ~/workspace/knowdo-release/apks/knowdo-$VN.apk
AAPT=~/workspace/tools/android-sdk/build-tools/34.0.0/aapt2
$AAPT dump badging ~/workspace/knowdo-release/apks/knowdo-$VN.apk > /tmp/badging.txt 2>&1
BADGE=$(head -1 /tmp/badging.txt)
SIZE=$(stat -c%s ~/workspace/knowdo-release/apks/knowdo-$VN.apk)
MD5=$(md5sum ~/workspace/knowdo-release/apks/knowdo-$VN.apk | cut -d' ' -f1)
SHORT=$(git rev-parse --short HEAD)
rm -rf /tmp/dexchk && mkdir -p /tmp/dexchk
unzip -o -q ~/workspace/knowdo-release/apks/knowdo-$VN.apk 'classes*.dex' -d /tmp/dexchk
DEXHIT=NONE
for f in /tmp/dexchk/classes*.dex; do
  if strings "$f" | grep -x "$SHORT" > /dev/null; then DEXHIT=$SHORT; fi
done
echo "VN=$VN VC_EXPECT=$VC BUILT_AT=$SHORT"
echo "BADGING: $BADGE"
echo "SIZE=$SIZE MD5=$MD5 DEX_SHORT_HIT=$DEXHIT"
git checkout -q release-split
