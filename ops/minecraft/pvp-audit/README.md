# PvP audit — 8 декабря 2026

## Подтверждённое состояние

Работающий WindSpigot 2.1.4 / Minecraft 1.8.8:

- improved-hit-detection=true, instant-interaction=true;
- hit-delay=20, max-reach=3.5, async.knockback=false;
- Grim Reach: block-impossible-hits=true, threshold=0.0005;
- ViaVersion fix-1_21-placement-rotation=true вызывает явную ошибку Grim в startup
  с предупреждением о false positives/bypasses. Исправление: только это значение false.
- Дополнительное предупреждение Grim о TAB+ViaVersion на клиентах новее 1.8:
  применена рекомендованная совместимость TAB compensate-for-packetevents-bug=true,
  TAB перезагружен штатной командой, внешний вид не меняется.
- Профиль knockback `mmc`: horizontal=0.5274, vertical=0, vertical-max=0,
  vertical-min=0.35, wtap-extra-horizontal=0.3272. Имя не подтверждает соответствие
  Minemen Club. По байткоду установленного EntityLiving сначала применяется max,
  затем min: сочетание min>max принудительно даёт 0.35 по вертикали. Профиль пока
  не меняется: требуется сравнение ощущений и реальных velocity в режимах.
- Одиночный снимок /tps: последний тик 6.26 мс. Это не нагрузочный тест и не
  доказательство отсутствия редких зависаний. Значения времени ниже — интервалы
  между запуском sync-задачи, не прямое измерение серверного MSPT.

## Временная диагностика

ApexPvpAudit 1.0.1, только OP/apexpvpaudit.admin:

```
/pvpaudit start Nick1 Nick2 120
/pvpaudit next
/pvpaudit status
/pvpaudit stop
```

start: два игрока онлайн в одном мире, длительность 10–300 секунд. next:
одна следующая обнаруженная пара с общим Alley Match, запись 180 секунд;
ожидание истекает через 15 минут. stop отменяет ожидание и завершает запись.
Без явного запуска плагин не ведёт запись боёв. Нет увеличения reach, снятия
периода неуязвимости, отмены Grim или изменения damage/velocity.

Что пишется для пары:

- USE_ENTITY ATTACK в ProtocolLib MONITOR, target entity ID и cancelled именно
  на этой стадии (другие packet-фильтры могут исполняться до/после неё);
- последовательность Bukkit RegisteredListener, изменение cancelled/base/final
  damage конкретным обработчиком; итог после последнего захваченного listener;
- собственный outgoing ENTITY_VELOCITY игрока;
- раз в секунду ping, мир/PvP, позиция, здоровье, noDamageTicks,
  maximumNoDamageTicks, spawn invulnerableTicks, abilities/entity invulnerability,
  GameMode и доступная информация Alley kit/state;
- флаги Grim через собственный EventBus API (только во время записи). Это контекст,
  не доказательство отмены именно данного удара. Bukkit compatibility bridge не включается; при недоступном API основной
  packet/damage audit продолжает работать;
- интервалы sync-тиков >75мс, максимальный интервал и счётчики.

Удар без Bukkit event не называется «потерянным попаданием»: до события может
сработать spawn protection, noDamageTicks, фильтр пакетов/античит, reach или
логика ядра. Сопоставление счётчиков само по себе не доказывает корректность
конкретной атаки. Для реального вывода нужны тесты с игроками и разным пингом.

Файл plugins/ApexPvpAudit/audit-<time>-Nick1-Nick2.jsonl содержит только боевые
метаданные, без чата, паролей, IP или полного содержимого пакетов. В памяти до
20 000 строк, очередь network→main до 1024, переполнение учитывается в summary.
Файл записывается асинхронно после stop, при выключении — синхронно.
Подмена обработчиков вызывает оригинальные RegisteredListener.callEvent
в исходном порядке, с прежним ignoreCancelled; после stop возвращаются именно
исходные экземпляры. При активной записи не перезагружать игровые плагины.

## Сборка и тест

Зависимости в .deps: ProtocolLib.jar и GrimAC.jar установленного сервера;
Spigot.jar берётся из minecraft-tab-plugin/.deps. Никаких зависимостей внутри JAR.

```
bash ops/minecraft/pvp-audit/build.sh
python3 ops/minecraft/pvp-audit/tests/run-server.py
```

Изолированный WindSpigot 1.8 на 127.0.0.1:25590 с настоящим ProtocolLib и двумя
клиентами protocol 47. Проверяются packet attack, разрешённый и отменённый урон,
точная атрибуция отмены тестовому плагину, slow tick gap, summary JSONL и
восстановление исходных listener-объектов/порядка. Этот тест не моделирует
боевые конфликты всех production-плагинов и не утверждает качество хитов «как MMC».

Выкладка: backup ViaVersion/config.yml, прежнего JAR при наличии и консоли;
штатный stop, конфиг false + ApexPvpAudit.jar, запуск старым start.sh.
Проверить отсутствие прежнего предупреждения Grim, готовность диагностического
плагина и команду status. Откат — вернуть конфиг и убрать новый JAR после stop.
После получения нужной записи выполнить stop; плагин можно убрать на следующем
плановом перезапуске. Глобальный /reload не использовать.

## Результат установки

Установлен ApexPvpAudit 1.0.1, подтверждены старт сервера и неактивный статус.
Родной typed Grim FlagEvent.Channel включается только на время записи, возвращает
исходный cancelled и не вычисляет verbose; deprecated Bukkit bridge не используется.
Предупреждение Grim о fix-1_21-placement-rotation после рестарта отсутствует.
Живых боевых данных на момент установки нет: онлайн один игрок. Запуск next
ожидает первую дуэль в течение 15 минут; по истечении можно повторить next
либо явно start с двумя никами. Тестовые результаты не выдаются за production.

## Разбор первой записи и TabGuard

Результат реальных Sumo/Boxing: `results/2026-12-08.md`. Найденное переподключение
TabGuard после TAB reload исправляется отдельным патчем, без изменений игровых
режимов. Сборка: `bash ops/minecraft/pvp-audit/build-tabguard.sh` с текущими
Alley.jar и ApexTierTests-before-tabguard.jar в .deps. Тест:
`python3 ops/minecraft/pvp-audit/tests/run-tabguard.py`. Он сначала воспроизводит
ошибку старого установленного класса, затем проверяет исправленный с реальным
TAB reload. Сборка заменяет только семейство классов TabGuard.
