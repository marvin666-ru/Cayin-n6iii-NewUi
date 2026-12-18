# Сборка release

[English](en/BUILD.md) · [Русский](BUILD.md)

Поддержка устройства: только Cayin N6iii / R202 / официальная прошивка 1.7 / Android 12. Среда сборки не расширяет эту совместимость.

## Требования

- Android Studio с поддержкой AGP 8.13.2; Gradle Wrapper 8.13 уже в проекте.
- JDK 17 для Gradle.
- SDK Platforms 31 и 36; Build Tools 35.0.0; Platform Tools.
- Build Tools 36.0.0 для shell-упаковщиков и проверки подписей.
- Для модулей: sh, zip, unzip, shasum; для локальных проверок публикации — Python 3.

Kotlin в проекте — 1.9.25, Compose compiler — 1.5.15. Приложение компилируется с API 36, но нацелено на API 31 и использует framework stubs Android 12 для Quickstep. Не обновляйте targetSdk или framework stubs отдельно от проверки системной интеграции.

## Android Studio

1. Откройте каталог с `settings.gradle`.
2. В настройках Gradle выберите JDK 17. Через SDK Manager установите перечисленные SDK.
3. Синхронизируйте проект и в Build Variants выберите `hifiWithQuickstepRelease` для корневого модуля приложения. `:player-ui` добавляется автоматически.
4. Для подписанной сборки: Build → Generate Signed App Bundle or APK → APK. Используйте собственное хранилище ключей и сохраняйте его вне репозитория.

Для терминала задайте `JAVA_HOME` на JDK 17 и при необходимости `ANDROID_SDK_ROOT` на SDK. Локальный `local.properties` с `sdk.dir` создаётся Studio и не публикуется.

```sh
./gradlew :assembleHifiWithQuickstepRelease :player-ui:lintRelease
```

Первому запуску нужен интернет для зависимостей. `--offline` применим только при заполненном локальном кэше. Debug для выпуска не нужен.

Результат: `build/outputs/apk/hifiWithQuickstep/release/Hi-Fi-Control-1.0.0-rc.4.apk`. Имя и версия больше не зависят от Git/CI. Источник версии — корневой `release.properties`: versionName 1.0.0-rc.4, versionCode 120011. Проверяйте также `output-metadata.json`. Это версия Hi-Fi Control, **не версия прошивки Cayin**.

versionCode продолжает старую последовательность после 120005 и увеличивается при каждом распространяемом обновлении, включая RC и финальный релиз. Для следующего выпуска — не менее 120012. versionName использует собственную схему приложения: 1.0.0-rc.3 → 1.0.0-rc.4 → 1.0.0. См. [правила Android](https://developer.android.com/studio/publish/versioning).

## Подпись

Можно настроить локальный `keystore.properties` по [примеру](../keystore.properties.example). Этот файл игнорируется Git. Не коммитьте ключ и пароли.

Проверка выбранного APK; путь задайте самостоятельно:

```sh
apk="/absolute/path/to/signed-release.apk"
tools="$ANDROID_SDK_ROOT/build-tools/36.0.0"
"$tools/aapt2" dump badging "$apk"
"$tools/apksigner" verify --min-sdk-version 31 --max-sdk-version 31 --print-certs "$apk"
shasum -a 256 "$apk"
```

Пакет должен быть `dev.hificontrol.n6launcher`. Для обновления уже установленной авторской сборки нужен тот же сертификат:

```text
f6fa8c0cfc48738acaabbbea1f2fea2042c57a410149a7ae5516baec57e34505
```

Самостоятельная сборка с другим ключом не обновит авторскую сборку обычной установкой. Не удаляйте установленное приложение без сохранения пользовательских данных. Системная копия в Magisk тоже должна иметь согласованную подпись.

`tools/sign-release.sh` — локальный помощник автора для macOS Keychain и его ключа. Он находит APK по output-metadata.json, а с `--input` принимает явно выбранный APK (в том числе тему). Это не универсальный способ получить авторскую подпись. Публичный сценарий — свой ключ через Studio или `keystore.properties`.

Официальное описание: [подпись приложений Android](https://developer.android.com/studio/publish/app-signing).

## Сборка модулей

См. [MODULES.md](MODULES.md). Gradle не заменяет закреплённый APK внутри UI Bundle автоматически. Успешная сборка не является проверкой звука, DLNA, жестов или шторки на плеере.
