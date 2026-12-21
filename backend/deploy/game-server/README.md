# Скрипт управления игровым сервером

`apex-panel.sh` лежит на игровом сервере в `/opt/minecraft/server/` и
вызывается панелью по SSH. Здесь он хранится, чтобы изменения были видны в
истории.

Установка после правки:

```bash
scp backend/deploy/game-server/apex-panel.sh root@168.113.181.145:/opt/minecraft/server/
ssh root@168.113.181.145 'chmod +x /opt/minecraft/server/apex-panel.sh'
```

Подкоманды: `status | players | plugins | console N | start | stop |
restart | cmd ... | get-start | set-start | files | read PATH | write PATH |
archives | apply-zip NAME | rm-archive NAME | backups | restore NAME`.

Важно: screen-сессия ищется по процессу java (`sid()`), а не по имени —
после нескольких перезапусков на сервере остаются висячие сессии
`*.minecraft`, и `screen -S minecraft` начинает путаться: команда в
консоль молча не доходит.

## apex-files.sh: мониторинг и файловый менеджер

Второй скрипт, нужен новым эндпоинтам `/api/admin/server/metrics`,
`/plugins-state`, `/fm/*`. Ставится так же, рядом с `apex-panel.sh`
(по явному решению владельца):

```bash
scp backend/deploy/game-server/apex-files.sh root@168.113.181.145:/opt/minecraft/server/
ssh root@168.113.181.145 'chmod +x /opt/minecraft/server/apex-files.sh'
```

Подкоманды: `metrics | plugins-state | ls | cat | put | put-new | mkdir |
touch | mv | trash | trash-ls | dl`. Копии перед правкой — в
`/opt/minecraft/panel-backups`, корзина — `/opt/minecraft/trash`.
Каталоги для проверки можно подменить переменными `APEX_DIR`, `APEX_PB`,
`APEX_TRASH` (на сервере они не заданы).

## Доступ веб-панели к игровому серверу

На сайте `GAME_SERVER_USER=apex-web-panel`, `GAME_SERVER_KEY` указывает на отдельный ключ панели, а `GAME_SERVER_KNOWN_HOSTS` — на файл с проверенным ключом игрового сервера. SSH и SCP требуют совпадения ключа хоста.

На игровом сервере `apex-web-panel.py` устанавливается в `/usr/local/libexec/apex-web-panel` с владельцем `root`. В `authorized_keys` технического пользователя задана команда входа, ограничение адресом VPS сайта и запрет перенаправлений. SFTP работает от технического пользователя. Список операций с повышенными правами проверяет установленный диспетчер. Minecraft и обработка игровых файлов выполняются от `apex-minecraft`.
