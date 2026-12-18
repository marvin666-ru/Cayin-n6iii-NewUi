# SystemUI и штатные настройки Hi-Fi Control

Поддержка: только **Cayin N6iii, R202, официальная прошивка 1.7, Android 12**.

Текущий кандидат: UI Bundle **1.21/code22** и Hi-Fi System Theme **1.6.0/code14**. UI Bundle 1.21 проверен на Cayin с RC2 в RU/EN/RU; подробности в docs/DEVICE_CHECK_RC2_2026-12-18.md.

- `ui-bundle/`: основной Magisk ZIP с системным лаунчером, правами, RRO и загрузочными скриптами.
- `hook-probe/`: APK темы LSPosed, область SystemUI и Settings; постоянная release-подпись с версии 1.6.0.
- `overlay-sources/`: редактируемые исходники закреплённых RRO.
- `palette-source/`: генератор палитр, не дополнительный модуль для установки поверх UI Bundle.

Сборка ZIP: `sh systemui-shade/ui-bundle/build-module.sh`.

Авторская подписанная сборка темы: `sh systemui-shade/hook-probe/build.sh`.

Без авторского ключа используйте `build.sh --unsigned` и собственную release-подпись. Автоматической debug-подписи у сборщика темы больше нет. Для выпуска используйте только перечисленные точки сборки.

[Состав и сборка](../docs/MODULES.md) · [Установка](../docs/INSTALL.md) · [Переход подписи темы](../docs/SIGNING.md) · [Откат](../docs/RECOVERY.md).

Первый переход с debug-темы требует отдельной переустановки только APK темы и повторной настройки LSPosed. Лаунчер, медиатеку и его данные ради этого не удаляют.
