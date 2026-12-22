# BuildFFA: ассисты

Принят PR #8, main 8bdcd52b2328ed93883b450bef9398cce575bad5.
https://github.com/MyDesole/apex-minecraft-plugins/pull/8

Установка 21 декабря 2026 года, 23:19 МСК.
Стадия /opt/minecraft/updates/buildffa-assists-20261221.
Резервная копия /opt/minecraft/backups/buildffa-assists-20261221-231938.
Заменены ApexBuildFFA.jar и отправщик ApexStatsSync.jar; конфиг и карты не менялись.

Нативная проверка с тремя протокольными клиентами на отдельном WindSpigot
и MongoDB: повторные удары помощника, исключение добившего, 10-секундное окно,
падение в бездну, антифарм, очистка при возрождении, копия и roundtrip Storage,
старые документы без поля assists. Также повторены кит, правила OP, спавны/NPC
и все пять масок островков. Маркер ASSISTS_PASS.

ApexStatsSync уже читает assists из текущих PlayerData и MongoDB. Старые
офлайн-документы без поля считаются нулём, как и загрузка legacy-профиля
самим BuildFFA. Передача абсолютная, раз в 30 секунд; API-кеш карточки — 60.

Откат: штатно остановить сервер, вернуть два JAR из резервной копии и запустить.
Не откатывать MongoDB: новые assists необходимо сохранить.
