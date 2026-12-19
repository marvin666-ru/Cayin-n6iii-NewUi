# Cayin n6iii NewUi

**[English](README.md) · [Русский](README.ru.md)**

**Hi-Fi Control** — оболочка и музыкальный плеер для **Cayin N6iii с аудиоплатой R202 на официальной прошивке 1.7 (Android 12 / API 31)**.

**Другие аудиоплаты, прошивки и устройства пока не поддерживаются.** R202 — сменная аудиоплата плеера, а не версия приложения. Проверять её нужно на самом устройстве; установщики не определяют надёжно все неподдерживаемые сочетания.

Проект объединяет домашний экран, коллекцию, медиатеку, очередь, воспроизведение, настройки и собственный экран блокировки. Есть DLNA-выход на сетевые MediaRenderer, в том числе WiiM Ultra. Аудиотракт Cayin используется на штатной прошивке; проект не содержит нового ядра или драйверов.

Текущий кандидат оболочки — **1.0.0-rc.5** (versionCode 120012). Обновление доступно в виде подписанного APK. **UI Bundle 1.23** доступен в выпуске RC4. Обновление **System Theme 1.7.47** доступно отдельно для официальной прошивки **1.7**.

**Русский и английский интерфейс:** включены начиная с RC2. Язык интерфейса следует языку Android. См. [статус локализации](docs/LOCALIZATION.md).

[Скачать RC 1.0.0-rc.5](https://github.com/marvin666-ru/Cayin-n6iii-NewUi/releases/tag/v1.0.0-rc.5) · [Скачать System Theme 1.7.47](https://github.com/marvin666-ru/Cayin-n6iii-NewUi/releases/tag/theme-v1.7.47) · [Предыдущая проверка RC3](docs/SCREEN_CONTROLLERS_2026-12-18.md) · [Проверка темы 1.6.3](docs/SHADE_MOTION_FIX_2026-12-18.md)

Английские снимки RC2 доступны в [English README](README.md#screenshots).

В RC5 кнопка меню коллекции больше не мерцает под боковой панелью. Чтобы прочитать одноимённый `.lrc` или `.txt` рядом с треком, нажмите на обложку в разделе «Сейчас играет».

В RC4 очередь, сетевые настройки и окна сканирования выделены в отдельные контроллеры. После перемотки на WiiM Ultra плеер сохраняет паузу и показывает новую позицию до продолжения. Оба режима перемотки проверены на Cayin N6iii / R202 с WiiM Ultra.

## Как выглядит оболочка

Реальные скриншоты с Cayin N6iii: Hi-Fi Control **1.0.0-rc.1**, тема **1.6.0**, плата R202 и официальная прошивка 1.7. Нажмите на изображение, чтобы открыть его в полном размере.

| Коллекция | Сейчас играет | Медиатека |
|:---:|:---:|:---:|
| <a href="docs/screenshots/collection.png"><img src="docs/screenshots/collection.png" width="240" alt="Коллекция альбомов Hi-Fi Control с каруселью обложек и мини-плеером"></a> | <a href="docs/screenshots/now-playing.png"><img src="docs/screenshots/now-playing.png" width="240" alt="Экран воспроизведения с обложкой, качеством FLAC и управлением"></a> | <a href="docs/screenshots/library.png"><img src="docs/screenshots/library.png" width="240" alt="Медиатека со списком треков, обложками и отметками HR и SR"></a> |

| Экран блокировки | Шторка уведомлений | Штатные настройки с нашей темой |
|:---:|:---:|:---:|
| <a href="docs/screenshots/lock-screen.png"><img src="docs/screenshots/lock-screen.png" width="240" alt="Экран блокировки Hi-Fi Control с часами, плеером и уведомлениями"></a> | <a href="docs/screenshots/notification-shade.png"><img src="docs/screenshots/notification-shade.png" width="240" alt="Частично раскрытая шторка с пятью плитками, яркостью, медиакарточкой и уведомлениями"></a> | <a href="docs/screenshots/android-settings.png"><img src="docs/screenshots/android-settings.png" width="240" alt="Штатные настройки Android в графитовой теме Hi-Fi Control"></a> |

Оформление шторки и штатных настроек использует UI Bundle и модуль темы LSPosed; установка одного APK лаунчера его не применяет. Подробнее — в [инструкции установки](docs/INSTALL.md).

## Документация

- [Сборка и подпись release](docs/BUILD.md)
- [Установка и обновление](docs/INSTALL.md)
- [Bluetooth-протокол управления для сторонних приложений](docs/REMOTE_CONTROL.md)
- [Подписи и переход темы на release-ключ](docs/SIGNING.md)
- [Root / Magisk](docs/ROOT.md)
- [Наши модули и их сборка](docs/MODULES.md)
- [Откат и проверки на устройстве](docs/RECOVERY.md)
- [Подготовка выпуска для GitHub](docs/RELEASING.md)

[Структура единого проекта](docs/PROJECT_STRUCTURE.md)

## Состав

| Компонент | Исходники | Назначение |
|---|---|---|
| Hi-Fi Control | `app/player-ui/`, `app/src/product/` и корневой Gradle-проект | Оболочка, плеер, медиатека, настройки |
| Launcher3 / Lawnchair / Quickstep | `app/src/main/java/` | Домашний экран, недавние и системная навигация |
| UI Bundle | [systemui-shade/ui-bundle](systemui-shade/ui-bundle/README.md) | Magisk: системная установка оболочки, права, RRO |
| [UI Performance 1.3](https://github.com/marvin666-ru/Cayin-n6iii-NewUi/releases/tag/ui-performance-v1.3) | [modules/ui-performance](modules/ui-performance/README.md) | Необязательный Magisk-модуль CPU/GPU |
| Hi-Fi System Theme | `systemui-shade/shade-theme/` | APK для LSPosed: шторка и штатные настройки |

Magisk и LSPosed — сторонние зависимости, не наши модули. APK темы устанавливается отдельно и не является ZIP для Magisk.

## Быстрый старт для разработчика

Откройте корень проекта в Android Studio. Используйте JDK 17, SDK Platforms 31 и 36, Build Tools 35.0.0. Для упаковщиков модулей дополнительно нужны Build Tools 36.0.0.

```sh
./gradlew :assembleHifiWithQuickstepRelease :player-ui:lintRelease
```

Продукт — `hifiWithQuickstepRelease`, пакет — `dev.hificontrol.n6launcher`. Результат находится в `build/outputs/apk/hifiWithQuickstep/release/`. Без локальной настройки подписи release APK не подписан.

Приложение и библиотека `:player-ui` входят в один APK. Каталоги библиотек SystemUI уже включены в проект; инициализация Git-подмодулей не требуется.

## Статус распространения

Предварительный выпуск оболочки **1.0.0-rc.5**, подписанный APK, манифест и контрольные суммы доступны в GitHub Releases. Локальные копии хранятся в distribution/releases/ и исключены из истории Git.

Первичное получение root и восстановление загрузочного раздела требуют отдельной проверки. Не используйте чужие патченные образы или образы другой прошивки. Обычная установка APK не предоставляет системных прав UI Bundle.

## Происхождение и лицензия

Основа — AOSP Launcher3 и Lawnchair 12 Alpha 5. Лицензия и уведомления авторов сохранены в [LICENSE.txt](LICENSE.txt), происхождение описано [отдельно](docs/UPSTREAM_LAWNCHAIR_README.md). Названия Cayin и Astell&Kern принадлежат их владельцам; проект не является официальной прошивкой производителя.

Локальные `previews/`, `reviews/`, `qa/`, ключи, пароли и результаты сборки исключены из Git. Не загружайте целиком рабочую папку через браузер: исключения Git в этом случае не применяются.
