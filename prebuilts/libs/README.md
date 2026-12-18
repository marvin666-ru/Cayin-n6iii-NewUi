# Зависимости Lawnchair / AOSP

Эти три JAR перенесены из Lawnchair 12 Alpha 5, а не извлечены из прошивки Cayin. Перед публикацией выполнено полное сравнение SHA-256 с файлами исходного коммита:

- Репозиторий: https://github.com/LawnchairLauncher/lawnchair
- Тег: `v12.0.0-alpha.5`
- Коммит: `56a18d71a3f4409d2ab6054814fa15cf9e8b3d17`

| Файл | SHA-256 |
|---|---|
| framework-12.jar | e2e1f22cf87a7da28ec200525194b3ae714b8c7a0ce20add877e52ee3028b30f |
| sysui_statslog.jar | 605c7f8ee029ba70007a991a7bbabb00d61fa3a0f6a09f6cc36ca0922f89aebf |
| wm_shell-aidls.jar | 341e06c2492f706871bbf1b597e7dd43d1a6205c48357e29bbde893ba7b7d1af |

[Исходные файлы в Lawnchair](https://github.com/LawnchairLauncher/lawnchair/tree/56a18d71a3f4409d2ab6054814fa15cf9e8b3d17/prebuilts/libs) · [лицензия исходного проекта](https://github.com/LawnchairLauncher/lawnchair/blob/56a18d71a3f4409d2ab6054814fa15cf9e8b3d17/LICENSE.txt).

Лицензия Apache 2.0 и авторские уведомления исходного проекта сохранены в корневом LICENSE.txt. Это библиотеки платформы Android для компиляции скрытых API и интерфейсов Quickstep; они не являются нашими исходниками или новой прошивкой устройства. Файлы производителя framework-res.apk, SystemUI.apk и загрузочные образы сюда не входят.

`framework-11.jar` удалён после отказа от недостижимой ветки Android 11: продукт поддерживает Android 12 / API 31. `framework-12.jar` используется только при компиляции и не включается в APK.
