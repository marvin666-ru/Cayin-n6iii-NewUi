# Cayin n6iii NewUi

**Hi-Fi Control** — оболочка и музыкальный плеер для **Cayin N6iii с аудиоплатой R202 на официальной прошивке 1.7 (Android 12 / API 31)**.

**Другие аудиоплаты, прошивки и устройства пока не поддерживаются.** R202 — сменная аудиоплата плеера, а не версия приложения. Проверять её нужно на самом устройстве; установщики не определяют надёжно все неподдерживаемые сочетания.

Проект объединяет домашний экран, коллекцию, медиатеку, очередь, воспроизведение, настройки и собственный экран блокировки. Есть DLNA-выход на сетевые MediaRenderer, в том числе WiiM Ultra. Аудиотракт Cayin используется на штатной прошивке; проект не содержит нового ядра или драйверов.

Версия кандидата: **1.0.0-rc.1** (versionCode 120006). Версия прошивки плеера остаётся **1.7**.

[Скачать RC 1.0.0-rc.1](https://github.com/marvin666-ru/Cayin-n6iii-NewUi/releases/tag/v1.0.0-rc.1) · [Проверка на устройстве](docs/DEVICE_CHECK_2026-12-18.md)

## Документация

- [Сборка и подпись release](docs/BUILD.md)
- [Установка и обновление](docs/INSTALL.md)
- [Подписи и переход темы на release-ключ](docs/SIGNING.md)
- [Root / Magisk](docs/ROOT.md)
- [Наши модули и их сборка](docs/MODULES.md)
- [Откат и проверки на устройстве](docs/RECOVERY.md)
- [Подготовка выпуска для GitHub](docs/RELEASING.md)

## Состав

| Компонент | Исходники | Назначение |
|---|---|---|
| Hi-Fi Control | `hifi/`, `hifi-flavor/` и корневой Gradle-проект | Оболочка, плеер, медиатека, настройки |
| Launcher3 / Lawnchair / Quickstep | `src/`, `lawnchair/`, `quickstep/` | Домашний экран, недавние и системная навигация |
| UI Bundle | [systemui-shade/ui-bundle](systemui-shade/ui-bundle/README.md) | Magisk: системная установка оболочки, права, RRO |
| UI Performance | [modules/ui-performance](modules/ui-performance/README.md) | Необязательный Magisk-модуль CPU/GPU |
| Hi-Fi System Theme | `systemui-shade/hook-probe/` | APK для LSPosed: шторка и штатные настройки |

Magisk и LSPosed — сторонние зависимости, не наши модули. APK темы устанавливается отдельно и не является ZIP для Magisk.

## Быстрый старт для разработчика

Откройте корень проекта в Android Studio. Используйте JDK 17, SDK Platforms 30, 31 и 36, Build Tools 35.0.0. Для упаковщиков модулей дополнительно нужны Build Tools 36.0.0.

```sh
./gradlew :assembleHifiWithQuickstepRelease :hifi:lintRelease
```

Продукт — `hifiWithQuickstepRelease`, пакет — `dev.hificontrol.n6launcher`. Результат находится в `build/outputs/apk/hifiWithQuickstep/release/`. Без локальной настройки подписи release APK не подписан.

Приложение и библиотека `:hifi` входят в один APK. Каталоги библиотек SystemUI уже включены в проект; инициализация Git-подмодулей не требуется.

## Статус распространения

Публикуется предварительный выпуск **1.0.0-rc.1**. Готовые APK, Magisk ZIP, manifest.json и SHA256SUMS находятся в GitHub Releases. Локальные копии хранятся в distribution/releases/ и исключены из истории Git.

Первичное получение root и восстановление загрузочного раздела требуют отдельной проверки. Не используйте чужие патченные образы или образы другой прошивки. Обычная установка APK не предоставляет системных прав UI Bundle.

## Происхождение и лицензия

Основа — AOSP Launcher3 и Lawnchair 12 Alpha 5. Лицензия и уведомления авторов сохранены в [LICENSE.txt](LICENSE.txt), происхождение описано [отдельно](docs/UPSTREAM_LAWNCHAIR_README.md). Названия Cayin и Astell&Kern принадлежат их владельцам; проект не является официальной прошивкой производителя.

Локальные `previews/`, `reviews/`, `qa/`, ключи, пароли и результаты сборки исключены из Git. Не загружайте целиком рабочую папку через браузер: исключения Git в этом случае не применяются.
