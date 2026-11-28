#!/usr/bin/env bash
# AMLand 构建脚本：javac + D8 + ZIP，不需要安装 Android Studio 或 Gradle。
#
# 需要：
#   - JDK 17（或用 JDK 环境变量指向它的目录）
#   - Android SDK（platforms;android-35 + build-tools;35.0.0），或用 SDK 环境变量指向 SDK 根目录
#   - AM++ 的 plugin-api 源码（脚本会自动 clone 到 .cache/am-plus-plus）
#
# 用法：
#   JDK=/path/to/jdk17 SDK=/path/to/android-sdk ./build.sh
#
set -euo pipefail

cd "$(dirname "$0")"

# ---- JDK ----
if [ -z "${JDK:-}" ]; then
  if [ -n "${JAVA_HOME:-}" ]; then
    JDK="$JAVA_HOME"
  else
    JAVAC_BIN="$(readlink -f "$(command -v javac || true)")"
    if [ -z "$JAVAC_BIN" ]; then
      echo "找不到 javac，请设置 JDK=/path/to/jdk17" >&2
      exit 1
    fi
    JDK="$(dirname "$(dirname "$JAVAC_BIN")")"
  fi
fi

# ---- Android SDK ----
if [ -z "${SDK:-}" ]; then
  SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
fi
if [ -z "${SDK:-}" ] || [ ! -f "$SDK/platforms/android-35/android.jar" ]; then
  echo "找不到 Android SDK（需要 platforms;android-35），请设置 SDK=/path/to/android-sdk" >&2
  exit 1
fi

ANDROID_JAR="$SDK/platforms/android-35/android.jar"
D8="$SDK/build-tools/35.0.0/lib/d8.jar"
if [ ! -f "$D8" ]; then
  echo "找不到 build-tools 35.0.0 的 d8.jar（$D8）" >&2
  exit 1
fi

# ---- AM++ plugin-api ----
AMPP_SRC="${AMPP_SRC:-}"
if [ -z "$AMPP_SRC" ]; then
  if [ ! -d .cache/am-plus-plus ]; then
    echo "[0/5] clone AM++ (plugin-api 来源)"
    git clone --depth 1 https://github.com/Zennmn/AM-plus-plus .cache/am-plus-plus
  fi
  AMPP_SRC=".cache/am-plus-plus/plugin-api/src/main/java"
fi
if [ ! -d "$AMPP_SRC" ]; then
  echo "找不到 AM++ plugin-api 源码：$AMPP_SRC" >&2
  exit 1
fi

VERSION="$(grep -o '"versionName": "[^"]*"' plugin.json | cut -d'"' -f4)"
ZIP_NAME="amland-${VERSION}.zip"

rm -rf out lib build
mkdir -p out/api lib out/plugin out/dex build/assets

echo "[1/5] 编译 plugin-api（compileOnly，不打进插件）"
"$JDK/bin/javac" --release 8 -cp "$ANDROID_JAR" -d out/api $(find "$AMPP_SRC" -name '*.java')
"$JDK/bin/jar" cf lib/ampp-plugin-api-v1.jar -C out/api .

echo "[2/5] 编译插件源码"
"$JDK/bin/javac" --release 8 -encoding UTF-8 \
  -cp "lib/ampp-plugin-api-v1.jar:$ANDROID_JAR" -d out/plugin \
  $(find src -name '*.java')

echo "[3/5] D8 -> classes.dex"
"$JDK/bin/java" -cp "$D8" com.android.tools.r8.D8 --release --min-api 26 \
  --lib "$ANDROID_JAR" --classpath lib/ampp-plugin-api-v1.jar \
  --output out/dex $(find out/plugin -name '*.class')

echo "[4/5] 打包 code.jar"
"$JDK/bin/jar" cf build/code.jar -C out/dex classes.dex
cp plugin.json build/

echo "[5/5] 打包插件 ZIP"
mkdir -p dist
rm -f "dist/$ZIP_NAME"
if command -v zip >/dev/null 2>&1; then
  (cd build && zip -qr "../dist/$ZIP_NAME" plugin.json code.jar assets)
else
  # 没有 zip 命令时用 python 兜底
  python3 - "$ZIP_NAME" <<'PY'
import os, sys, zipfile
name = sys.argv[1]
with zipfile.ZipFile(os.path.join('dist', name), 'w', zipfile.ZIP_DEFLATED) as z:
    z.write(os.path.join('build', 'plugin.json'), 'plugin.json')
    z.write(os.path.join('build', 'code.jar'), 'code.jar')
    z.writestr('assets/', b'')
PY
fi
echo "done: dist/$ZIP_NAME"
