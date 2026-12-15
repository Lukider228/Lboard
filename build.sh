#!/bin/bash
# Сборка клавиатуры Lboard: на самом телефоне, без gradle.
# Цепочка та же, что у панели: javac -> D8 -> aapt -> zipalign -> apksigner.
set -e

T="$(cd "$(dirname "$0")" && pwd)"
B="${APK_DIR:-/root/phone/apk}"                       # r8.jar и рабочая папка сборки
W="${WORK:-$B/work-lboard}"
STUBS="$T/stubs"; [ -d "$STUBS" ] || STUBS="$B/stubs"   # заглушки Android для javac
R8="${R8:-$B/r8.jar}"
FRAMEWORK="${FRAMEWORK:-/usr/share/android-framework-res/framework-res.apk}"
OUT="$T/lboard.apk"
# свой ключ Lboard: им подписываются все версии, без него обновить установленное нельзя.
# В репозиторий ключ не входит: для своей сборки задать LBOARD_KEYSTORE и LBOARD_STOREPASS.
KEYSTORE="${LBOARD_KEYSTORE:-$T/signing/lboard.keystore}"
STOREPASS="${LBOARD_STOREPASS:-$(cat "$T/signing/password.txt")}"

say() { echo; echo "=== $* ==="; }

say "подготовка"
rm -rf "$W"; mkdir -p "$W/src/dev/lukider/lboard" "$W/classes" "$W/stubs" "$W/res"
cp "$T/AndroidManifest.xml" "$W/AndroidManifest.xml"
cp "$T"/*.java "$W/src/dev/lukider/lboard/"
# Версия в окне настроек берётся из манифеста: руками её забывали менять (1.7.1 вышла с подписью "1.7").
VER=$(grep -o 'versionName="[^"]*"' "$T/AndroidManifest.xml" | cut -d'"' -f2)
sed -i "s/static final String VERSION = \"[^\"]*\";/static final String VERSION = \"$VER\";/" "$W/src/dev/lukider/lboard/Brand.java"
grep -q "VERSION = \"$VER\"" "$W/src/dev/lukider/lboard/Brand.java" || { echo "ОШИБКА: версия не подставилась"; exit 1; }
echo "  версия $VER"
cp -r "$T/res/." "$W/res/"

say "1/6 компилирую заглушки Android"
find "$STUBS" -name '*.java' > "$W/stubs.list"
javac -nowarn -source 8 -target 8 -implicit:none -d "$W/stubs" @"$W/stubs.list" 2>&1 \
  | grep -v 'bootstrap class path' || true
echo "  заглушек: $(find "$W/stubs" -name '*.class' | wc -l)"

say "2/6 компилирую приложение"
# javac при ошибке в одном файле всё равно может записать остальные классы, и без проверки
# собрался бы APK без класса, который падает при первом обращении. Поэтому смотрим код выхода.
if ! javac -nowarn -source 8 -target 8 -implicit:none -encoding UTF-8 \
      -classpath "$W/stubs" -d "$W/classes" \
      "$W"/src/dev/lukider/lboard/*.java > "$W/javac.log" 2>&1; then
  grep -v 'bootstrap class path' "$W/javac.log"
  echo "ОШИБКА: не скомпилировалось"; exit 1
fi
N=$(find "$W/classes" -name '*.class' | wc -l)
echo "  классов: $N"

say "3/6 перевожу в dex"
java -cp "$R8" com.android.tools.r8.D8 --release --min-api 24 \
     --output "$W" $(find "$W/classes" -name '*.class')
echo "  dex: $(stat -c %s "$W/classes.dex") байт"

say "4/6 упаковываю ресурсы"
cd "$W"
aapt package -f -M AndroidManifest.xml -S "$W/res" -A "$T/assets" -I "$FRAMEWORK" -F "$W/base.apk"
aapt add "$W/base.apk" classes.dex > /dev/null
# перевод без интернета: движок slimt под arm64 (собирает native/build.sh)
if [ -f "$T/native/lib/arm64-v8a/liblboard_tr.so" ]; then
  rm -rf "$W/lib"; mkdir -p "$W/lib/arm64-v8a"; cp "$T"/native/lib/arm64-v8a/*.so "$W/lib/arm64-v8a/"
  aapt add "$W/base.apk" lib/arm64-v8a/liblboard_tr.so lib/arm64-v8a/libc++_shared.so > /dev/null
fi
echo "  внутри:"; unzip -l "$W/base.apk" | tail -8 | sed 's/^/    /'

say "5/6 выравниваю"
zipalign -f 4 "$W/base.apk" "$W/aligned.apk"

say "6/6 подписываю"
rm -f "$OUT"
apksigner sign --ks "$KEYSTORE" --ks-pass "pass:$STOREPASS" --key-pass "pass:$STOREPASS" \
  --out "$OUT" "$W/aligned.apk"
apksigner verify "$OUT" && echo "  подпись: в порядке"

say "ГОТОВО"
echo "  $OUT — $(stat -c %s "$OUT") байт"
