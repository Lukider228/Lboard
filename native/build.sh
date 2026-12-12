#!/bin/bash
# Движок перевода без интернета для Lboard: slimt (ответвление DavidVentura/slimt, GPL-2.0, коммит в slimt.commit)
# собирается под Android компилятором Termux (clang цели aarch64-linux-android24), cmake из Debian.
# Итог: native/lib/arm64-v8a/liblboard_tr.so и libc++_shared.so (из Termux), их кладёт в APK build.sh.
# Правки в исходниках slimt: -Werror снят (clang 21 шумит предупреждениями). Компиляция низким приоритетом в 2 потока.
set -e
N=$(cd "$(dirname "$0")" && pwd)
T=/data/data/com.termux/files/usr
B=${SLIMT_BUILD:-/root/.cache/lboard-slimt}
mkdir -p "$B" "$N/lib/arm64-v8a"
cat > "$B/android.cmake" <<EOT
set(CMAKE_SYSTEM_NAME Linux)
set(CMAKE_SYSTEM_PROCESSOR aarch64)
set(CMAKE_C_COMPILER $T/bin/clang)
set(CMAKE_CXX_COMPILER $T/bin/clang++)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)
set(CMAKE_C_FLAGS_INIT "-fPIC -ffunction-sections -fdata-sections")
set(CMAKE_CXX_FLAGS_INIT "-fPIC -ffunction-sections -fdata-sections")
EOT
cd "$B"
[ -f Makefile ] || nice -n 19 cmake "$N/slimt" -DCMAKE_TOOLCHAIN_FILE="$B/android.cmake" -DCMAKE_BUILD_TYPE=Release \
    -DUSE_NEON=ON -DBUILD_SHARED=OFF -DBUILD_STATIC=ON > cmake.log
nice -n 19 make -j2 slimt-static > make.log
# cpuinfo для Android берёт свойства системы: этот файл cmake при CMAKE_SYSTEM_NAME=Linux не собирает
C="$N/slimt/3rd-party/ruy/third_party/cpuinfo"
nice -n 19 $T/bin/clang -O2 -fPIC -c -D_GNU_SOURCE -I"$C/include" -I"$C/src" -I"$C/deps/clog/include" \
    "$C/src/arm/android/properties.c" -o props.o
L="$B/slimt/libslimt.a $(find "$B/3rd-party" -name '*.a' | tr '\n' ' ') props.o"
INC="-I$N/slimt -I$B -I$N/slimt/3rd-party/sentencepiece/src -I$B/3rd-party/sentencepiece"
nice -n 19 $T/bin/clang++ -std=c++20 -O2 -shared -fvisibility=hidden $INC "$N/lboard_tr.cpp" \
    -Wl,--start-group $L -Wl,--end-group -llog -Wl,--gc-sections -Wl,-soname,liblboard_tr.so -s \
    -o "$N/lib/arm64-v8a/liblboard_tr.so"
cp "$T/lib/libc++_shared.so" "$N/lib/arm64-v8a/"
# проверочная программа: native/lboard-tr <папка> <пара> <слоёв декодера> < текст
nice -n 19 $T/bin/clang++ -std=c++20 -O2 -DLBOARD_TR_MAIN $INC "$N/lboard_tr.cpp" \
    -Wl,--start-group $L -Wl,--end-group -llog -o "$B/lboard-tr"
ls -la "$N/lib/arm64-v8a"
