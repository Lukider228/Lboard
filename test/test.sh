#!/bin/bash
# Проверка логики набора без телефона: поддельное поле ввода (с опаздывающими извещениями,
# как на загруженном телефоне), настоящие словари и быстрые вставки.
#   bash test/test.sh            логика набора
#   bash test/test.sh слова ...  что автоисправление сделает с этими словами
#   bash test/test.sh forms <слово> <начало> ...     формы под соседнее слово (FormCheck)
#   bash test/test.sh real [-v]                     настоящие опечатки пользователя (RealCheck, test/real)
#   bash test/test.sh ctx <пары> <фразы> [N] [sweep]   учёт фразы (ContextCheck)
#   bash test/test.sh tap typos | tap words <файл>   исправление с касаниями пальца (TapCheck)
set -e
T=/root/phone/lboard
W=$(mktemp -d)
trap 'rm -rf "$W"' EXIT
find /root/phone/apk/stubs -name '*.java' > "$W/stubs.list"
javac -nowarn -source 8 -target 8 -implicit:none -d "$W/stubs" @"$W/stubs.list" 2>&1 | grep -v 'bootstrap' || true
javac -nowarn -encoding UTF-8 -cp "$W/stubs" -d "$W/cls" "$T"/*.java "$T"/test/*.java 2>&1 | grep -v 'bootstrap\|^Note' || true
RUN="java -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -cp $W/cls:$W/stubs"
if [ "$1" = "tap" ]; then shift; LC_ALL=C.UTF-8 nice -n 15 $RUN dev.lukider.lboard.TapCheck "$@"
elif [ "$1" = "ctx" ]; then shift; LC_ALL=C.UTF-8 nice -n 15 $RUN dev.lukider.lboard.ContextCheck "$@"
elif [ "$1" = "touch" ]; then shift; LC_ALL=C.UTF-8 nice -n 15 $RUN dev.lukider.lboard.TouchCheck "$@"
elif [ "$1" = "phrase" ]; then shift; LC_ALL=C.UTF-8 nice -n 15 $RUN dev.lukider.lboard.PhraseCheck "$@"
elif [ "$1" = "offline" ]; then shift; LC_ALL=C.UTF-8 $RUN dev.lukider.lboard.OfflineCheck "$@"
elif [ "$1" = "forms" ]; then shift; LC_ALL=C.UTF-8 nice -n 15 $RUN dev.lukider.lboard.FormCheck "$@"
elif [ "$1" = "real" ]; then shift; LC_ALL=C.UTF-8 nice -n 15 $RUN dev.lukider.lboard.RealCheck "$@"
elif [ "$1" = "aim" ]; then shift; LC_ALL=C.UTF-8 nice -n 15 $RUN dev.lukider.lboard.AimCheck "$@"
elif [ $# -gt 0 ]; then LC_ALL=C.UTF-8 nice -n 15 $RUN dev.lukider.lboard.DictCheck "$@"
else LC_ALL=C.UTF-8 nice -n 15 $RUN dev.lukider.lboard.FlowCheck "$W/data"; fi
