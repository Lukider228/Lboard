#!/bin/bash
# Кадры анимаций приложения тем же кодом, что на телефоне: android.graphics здесь свой, поверх Java2D (рисует в PNG).
#   bash test/render/render.sh intro <с> <по> <шаг> <столбцов> <масштаб> <файл.png> [crop]   интро (crop: только знак)
#   bash test/render/render.sh seg <было> <стало> <файл.png>                                  выбор из нескольких
#   bash test/render/render.sh toggle on|off <файл.png>                                       переключатель
# Время в коде приложения подменяется (System.nanoTime -> Clock.now), сам код не меняется.
set -e
R=/root/phone/lboard/test/render
W=$(mktemp -d)
trap 'rm -rf "$W"' EXIT
mkdir -p "$W/src/dev/lukider/lboard"
for f in IntroView Ui Brand Demos; do sed 's/System\.nanoTime()/Clock.now()/g' /root/phone/lboard/$f.java > "$W/src/dev/lukider/lboard/$f.java"; done
cp "$R/Render.java" "$R/Clock.java" "$W/src/dev/lukider/lboard/"
cp -r "$R/android" "$W/src/"
javac -nowarn -encoding UTF-8 -d "$W/cls" $(find "$W/src" -name '*.java') 2>&1 | grep -v '^Note' || true
nice -n 10 java -Djava.awt.headless=true -cp "$W/cls" dev.lukider.lboard.Render "$@"
