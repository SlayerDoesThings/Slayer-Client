#!/bin/bash
# Builds both launcher editions: Reliable Client (public, no code) and Reliable Dev Client (access code).
set -e
cd "$(dirname "$0")/.."
python3 scripts/make-news.py
for ED in public dev; do
  if [ "$ED" = dev ]; then NAME="Reliable Dev Client"; APPID="dev.slayer.launcher"; DEF="-DDEV=1"; else NAME="Reliable Client"; APPID="dev.reliable.client"; DEF=""; fi
  echo "{\"edition\":\"$ED\"}" > app/edition.json
  rm -rf dist/win-unpacked
  npx electron-builder --win dir --x64 -c.productName="$NAME" -c.executableName="$NAME" -c.appId="$APPID" 2>&1 | grep -E "icon|⨯" || true
  (cd installer && makensis -V2 $DEF setup.nsi)
done
echo '{"edition":"dev"}' > app/edition.json
ls -la dist/*.exe
