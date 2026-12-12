# Lboard

Клавиатура для Android от Lukider. Русская, украинская и английская раскладки, подсказки и автоисправление,
перевод (в том числе без интернета), буфер обмена с историей, эмодзи и гифки, быстрые вставки, темы.

## Сборка

Собирается без Gradle и Android Studio, обычными инструментами Debian:

```
apt install openjdk-21-jdk-headless aapt zipalign apksigner android-framework-res
```

Ещё нужен D8 из Android SDK: `r8.jar` с dl.google.com/android/maven2/com/android/tools/r8/.
Вместо android.jar используются свои заглушки в `stubs/`.

```
R8=/путь/к/r8.jar WORK=/tmp/lboard-work \
LBOARD_KEYSTORE=свой.keystore LBOARD_STOREPASS=пароль \
bash build.sh
```

Перевод без интернета работает через движок slimt (`native/slimt`), он собирается отдельно
под arm64 Android: `bash native/build.sh` (нужен clang из Termux и cmake).
Без него сборка тоже пройдёт, перевод тогда только через сеть.

Проверки набора без телефона: `bash test/test.sh`.

## Лицензия

GNU GPL версии 2 или новее, см. `LICENSE`. Чужие данные и библиотеки, их авторы и лицензии
перечислены в `assets/licenses.txt` (то же в приложении: Настройки, Лицензии).
