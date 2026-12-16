# AURA VPN · Android

Независимая некоммерческая адаптация [Hiddify 5.9.15](https://github.com/hiddify/hiddify-app/tree/v5.9.15). [Полный исходный код в форке](https://github.com/umar3767/hiddify-app/tree/aura) и [оригинальная лицензия](https://github.com/hiddify/hiddify-app/blob/v5.9.15/LICENSE.md). Применяются те же условия, см. LICENSE.md. Проект не связан с Hiddify, Aether, Cloudflare, Psiphon или TikTok.

Новый главный экран AURA, выбор Aether из регионального каталога Hiddify после согласия, режим только для установленного TikTok и восстановление при неожиданной ошибке активной сессии. Убраны автоматические предложения обновить оригинальное приложение и подписаться на канал. Сетевой движок, протоколы, обновление подписок и диагностика сохранены. Старый клиент доступен в [истории Git](https://github.com/umar3767/AURA-VPN/tree/2759a74).

## Использование

Скачайте AURA-VPN-Android из [GitHub Actions](https://github.com/umar3767/AURA-VPN/actions/workflows/android.yml). Для личного тестирования используется отладочная подпись. Если Android отклоняет обновление из-за другой подписи, сначала сохраните нужные данные, затем удалите старую версию.

Для Узбекистана выберите «Другие». Нажмите «Добавить Aether», изучите условия поставщиков и подтвердите импорт. При недоступности каталога можно импортировать свой профиль через «+». Для запуска нажмите кнопку соединения и подтвердите запрос Android. В режиме TikTok выберите конкретную установленную версию до подключения. Доступность сервисов и задержка зависят от сети.

## Сборка

Flutter 3.38.5, JDK 17, Android SDK 36 и NDK 28.2.13676358. Дополнительные платформы плагинов перечислены в workflow. Из чистого каталога сборки выполните

    bash scripts/prepare.sh
    bash scripts/check.sh
    (cd build/client && flutter build apk --no-pub --debug -t lib/main_prod.dart --target-platform android-arm,android-arm64,android-x64)
    bash scripts/verify.sh build/client/build/app/outputs/flutter-apk/app-debug.apk

В aura/ находятся новые исходники. scripts/adapt.py применяет изменения к точному коммиту оригинала. Перед сборкой проверяется совпадение с публичным форком по aura/revision. Версия [ядра](https://github.com/hiddify/hiddify-core/tree/4e5a9a357003d0a995360586702fd24c53042e3f) соответствует официальному AAR релиза v5.9.15, а не ветке разработки подмодуля. См. [лицензию ядра](https://github.com/hiddify/hiddify-core/blob/v5.9.15/LICENSE.md). Распространяйте APK вместе с архивами исходников из соответствующей сборки Actions.
