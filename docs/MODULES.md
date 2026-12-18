# Наши модули

[English](en/MODULES.md) · [Русский](MODULES.md)

Поддержка всех перечисленных компонентов: **только Cayin N6iii / R202 / официальная прошивка 1.7 / Android 12**. Проверки модели/API/узлов в скриптах неполные: они не заменяют ручную проверку платы и версии прошивки.

| Компонент | ID | Версия локального кандидата | Формат |
|---|---|---|---|
| UI Bundle | `hifi_n6iii_ui_bundle` | 1.21 / code 22 | ZIP Magisk |
| UI Performance | `cayin_n6iii_ui_perf` | 1.1 / code 2 | ZIP Magisk |
| Hi-Fi System Theme | `dev.hificontrol.n6iii.shadeprobe` | 1.6.0 / code 14 | APK LSPosed |

Третья строка не является Magisk-модулем. Сторонний LSPosed и Magisk не входят в наш архив.

## UI Bundle

Исходники и установочное дерево: `systemui-shade/ui-bundle/`. В ZIP входят системный APK оболочки, 12 RRO APK, XML прав и скрипты применения палитры/иконок после загрузки.

```sh
sh systemui-shade/ui-bundle/build-module.sh
```

Выход: `systemui-shade/ui-bundle/build/hifi-n6iii-ui-bundle.zip`. Упаковщик не запускает Android-скрипты и не устанавливает ZIP. Он проверяет пакет, versionCode/versionName, действительность подписи для API 31, один закреплённый сертификат и SHA-256 файлов prebuilt.

Сборка ZIP использует **закреплённый APK**, а не автоматически результат Gradle. Ожидаемую версию она читает из корневого release.properties. Для его обновления следуйте [инструкции prebuilt](../systemui-shade/ui-bundle/README.md#update-the-launcher-prebuilt). Свежая Git-сборка может иметь другую строку версии; согласуйте ожидаемые поля явно, не отключая проверку.

Текущий кандидат 1.21 содержит release 1.0.0-rc.2/code120007 с EN/RU и прежним сертификатом. Он установлен и проверен в RU → EN → RU: [отчёт RC2](DEVICE_CHECK_RC2_2026-12-18.md). Описанные далее первоначальные проверки относятся к прежнему 1.20. Загрузочные скрипты и RRO не менялись. ZIP1.20 установлен и проверен после перезагрузки на Cayin18 декабря 2026. Ограничения теста и отдельная ошибка загрузки описаны в [отчёте](DEVICE_CHECK_2026-12-18.md).

Источники RRO находятся в `systemui-shade/overlay-sources/`. Их проверка требует framework-res.apk и SystemUI конкретной прошивки; эти закрытые платформенные входные файлы не публикуются. Совпадение восстановленных ресурсов не означает побайтовое воспроизведение подписанных APK.

## UI Performance

```sh
sh modules/ui-performance/build-module.sh
```

Выход: `modules/ui-performance/build/cayin-n6iii-ui-performance.zip`.

CPU: governor performance; минимум GPU при включённом экране — 600 МГц, при выключенном — 320 МГц. Максимальная частота, напряжения и термозащита не меняются. Переключение основано на событии и проверке состояния подсветки; постоянного опроса экрана нет. Это не гарантирует прирост FPS и может увеличивать расход батареи.

Установка и удаление описаны в [INSTALL.md](INSTALL.md) и [RECOVERY.md](RECOVERY.md). `original_state` и `apply.log` создаются на устройстве, не должны поставляться внутри ZIP. Скрипты установки/загрузки/удаления на Mac вручную не запускать.

## APK темы

Исходники: `systemui-shade/hook-probe/`. Нужны JDK 17, SDK Platform 31 и Build Tools 36.0.0. Debug-подпись из сборщика удалена.

Авторская сборка с постоянной подписью использует существующий ключ и пароль в macOS Keychain:

```sh
sh systemui-shade/hook-probe/build.sh
```

Выход: `systemui-shade/hook-probe/build/hifi-system-theme-release.apk`.

Для самостоятельной сборки без доступа к авторскому ключу:

```sh
sh systemui-shade/hook-probe/build.sh --unsigned
```

Выход: `systemui-shade/hook-probe/build/hifi-system-theme-unsigned.apk`. Подпишите его собственным постоянным ключом через apksigner; unsigned APK установить нельзя. Чужой ключ не обновит авторский пакет. Старый HIFI_DEBUG_KEYSTORE больше не используется.

Постоянный сертификат темы совпадает с сертификатом лаунчера:
`f6fa8c0cfc48738acaabbbea1f2fea2042c57a410149a7ae5516baec57e34505`.
Ключ и пароли находятся вне проекта. Первая миграция со старой debug-темы требует переустановки темы: [SIGNING.md](SIGNING.md).

Область LSPosed — только SystemUI и Settings. Генератор `systemui-shade/palette-source/` сохранён как исходник палитр; его старый standalone-пакет не является дополнительным модулем для установки поверх UI Bundle.

## Подготовленные файлы

Локальные копии для будущих GitHub Releases находятся в `distribution/releases/1.0.0-rc.1/`: два ZIP, APK оболочки, APK темы, SHA256SUMS и manifest.json. Каталог исключён из Git. Там же явно отмечены подписи, происхождение и ограничения проверки.
