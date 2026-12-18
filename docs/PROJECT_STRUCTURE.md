# Единый проект оболочки

Открывать в Android Studio нужно корень репозитория. Команда release:

```sh
./gradlew :assembleHifiWithQuickstepRelease :player-ui:lintRelease
```

Launcher3, Lawnchair, Quickstep, SystemUI shared, загрузчик иконок и код поиска
встроены в приложение: `app/src/main/java`. AIDL находятся в `app/src/main/aidl`,
protobuf — в `app/src/main/proto`. Шесть прежних библиотечных Gradle-проектов
больше не участвуют в сборке. Ветка совместимости Android 11 и её framework JAR
удалены: минимальная версия продукта — API 31.

`app/player-ui` — наша внутренняя библиотека экранов и плеера на Java 17.
Это не отдельный лаунчер: оба модуля собираются в один APK. Граница компиляции
сохранена, чтобы обычные SDK API UI не смешивались со скрытыми API Android 12.
Имена пакетов, системных компонентов и AIDL-дескрипторы сохранены.

Приоритет ресурсов прежний: main → унаследованные слои Lawnchair / Quickstep →
Cayin. Каталоги: `app/src/main/res`, `app/src/lawnchair/res`,
`app/src/quickstep/res`, `app/src/product/res`; манифесты лежат рядом.
`app/schemas` фиксирует существующую схему Room, а не меняет базу данных.

Framework Android 12 используется только для компиляции. AndroidX/Maven,
Magisk/LSPosed и отдельная тема SystemUI не входят в это объединение исходников.
Лицензионные заголовки, LICENSE.txt и NOTICE сохранены.

После каждого этапа проверяется release. Сборка и сравнение манифеста/ресурсов
не заменяют проверки Cayin: Домой/Назад/недавние, звук через 4.4 мм, блокировка
и WiiM/DLNA. Установка на устройство в эту работу не входит.
