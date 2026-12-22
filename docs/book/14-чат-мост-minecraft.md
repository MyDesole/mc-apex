## Реальное время: чат, каналы и мост к Minecraft-серверу

Транспорт — Laravel Reverb (протокол Pusher). Внутри доменов нет ни одной очереди на рассылку: все события реализуют `ShouldBroadcastNow`, поэтому HTTP-запрос отправки сообщения не завершается, пока событие не отдано в Reverb. Ниже — только то, что есть в коде; где чего-то нет, это сказано прямо.

### 17.1. Что в проекте называется «бриджем»

Первое, что нужно зафиксировать, потому что название обманывает: `backend/app/Domains/Bridge/` (26 файлов) — это не сетевой мост к игровым серверам. Это домен **бридж-тестов**: каталог видов бриджа (speedbridge, godbridge, telly), заявки игроков с видео, проверка бридж-тестером, звания бриджера и очки в топ.

Мост «сайт ↔ Minecraft-сервер» — это два других места:

| Что | Где | Роль |
|---|---|---|
| Приём запросов от плагина сервера | `backend/app/Domains/Minecraft/` + `EnsureMinecraftServer` | единственный вход с игрового сервера |
| Общий секрет сервера | `config/services.php` → `minecraft.server_key`, заголовок `X-Minecraft-Server-Key` | аутентификация плагина |
| Статус сервера (онлайн, игроки, версия) | `MinecraftStatusService` (Server List Ping) | сайт сам опрашивает сервер по TCP |
| Скин игрока | `MinecraftSkinService` (Mojang API) | сайт сам ходит к Mojang |

Соответственно в домене `Bridge` **в коде отсутствует** идентификация серверов, ключи, heartbeat, синхронизация игроков и статус онлайн. Всё это — в `Minecraft`, раздел 17.14.

### 17.2. Транспорт: конфигурация Reverb и подключение фронтенда

`config/broadcasting.php` — стандартная заготовка Laravel, из неё реально используется одно соединение:

| Ключ | Значение в коде | Комментарий |
|---|---|---|
| `default` | `env('BROADCAST_CONNECTION', 'null')` | в `backend/.env.example` стоит `BROADCAST_CONNECTION=log`, в проде — `reverb` |
| `connections.reverb.driver` | `reverb` | |
| `key` / `secret` / `app_id` | `REVERB_APP_KEY` / `REVERB_APP_SECRET` / `REVERB_APP_ID` | те же значения, что в приложении Reverb |
| `options.host` | `REVERB_HOST` | |
| `options.port` | `REVERB_PORT`, по умолчанию `443` | |
| `options.scheme` / `useTLS` | `REVERB_SCHEME` (по умолчанию `https`), `useTLS = scheme === 'https'` | |

`config/reverb.php` — сервер и приложение:

| Параметр | Значение | Смысл в проекте |
|---|---|---|
| `servers.reverb.host` / `port` | `REVERB_SERVER_HOST` (0.0.0.0) / `REVERB_SERVER_PORT` (8080) | куда биндится процесс `reverb:start` |
| `servers.reverb.max_request_size` | `REVERB_MAX_REQUEST_SIZE`, 10 000 байт | лимит входящего сообщения |
| `servers.reverb.scaling.enabled` | `false` по умолчанию, Redis при включении | горизонтальное масштабирование не включено |
| `apps.provider` | `config` | одно приложение из переменных окружения |
| `apps[0].allowed_origins` | `['*']` | CORS сокета открыт |
| `apps[0].ping_interval` / `activity_timeout` | 60 / 30 секунд | |
| `apps[0].max_message_size` | `REVERB_APP_MAX_MESSAGE_SIZE`, 10 000 байт | **меньше**, чем лимит текста сообщения (5 000 символов), см. 17.11 |
| `apps[0].accept_client_events_from` | `members` | клиентские события разрешены, но фронтенд их не шлёт: `whisper` в `frontend/src` отсутствует |
| `apps[0].rate_limiting.enabled` | `false` по умолчанию | rate limit сокета выключен |

Фронтенд подключается в `frontend/src/echo.js`. Ключевое: адрес и порт задаются всегда, включая https, иначе pusher-js строит `wss://host:80`; транспорт не перечисляется вручную (иначе соединение сразу падало в `failed`):

```js
// frontend/src/echo.js, фрагмент options()
return {
  broadcaster: 'reverb',
  key: KEY,
  wsHost: host,
  wsPort: port,
  wssPort: port,          // оба порта одинаковые: иначе wss уйдёт на порт 80
  forceTLS: secure,
  authEndpoint: '/broadcasting/auth',
  activityTimeout: 30000,
}
```

Сверху — сторож соединения (`startWatchdog`, интервал 15 с): состояния `failed`, `unavailable`, `disconnected` и «залипший» `connecting` дольше 45 с приводят к `resetEcho()` — полному пересозданию Echo. Пересоздание увеличивает реактивный счётчик `echoGeneration`, на который подписаны все подписки в приложении, поэтому они восстанавливаются сами, без перезагрузки страницы. Дополнительно `resetEcho()` вызывается по `online` и по возврату вкладки из фона.

Роут `/broadcasting/auth` framework регистрирует сам (`withRouting(channels: ...)` в `bootstrap/app.php`), CSRF для него исключён явно, API работает в `statefulApi()` — авторизация канала идёт по Sanctum-cookie.

### 17.3. Каналы вебсокетов

`backend/routes/channels.php` — 21 строка, два канала. Это весь список:

```php
// backend/routes/channels.php
Broadcast::channel('App.Models.User.{id}', function ($user, $id) {
    return (int) $user->id === (int) $id;
});

Broadcast::channel('online', function ($user) {
    return [
        'id' => (int) $user->id,
        'username' => $user->username,
    ];
});
```

| Канал | Тип | Кто может подписаться | Что приходит |
|---|---|---|---|
| `App.Models.User.{id}` | private | только сам пользователь (`(int) $user->id === (int) $id`) | все события чата и уведомлений: `message.sent`, `messages.read`, `user.typing`, `conversation.changed`, `notification.created` |
| `online` | presence | любой авторизованный | список участников канала: `{id, username}`; вход/выход видны всем подписчикам |
| `activity` | public | кто угодно, авторизация не нужна | `activity.recorded` — лента «Сейчас на APEX» |

Три следствия, важных для архитектуры:

1. **Канала на диалог нет.** Ни `conversation.{id}`, ни `chat.{id}` в `channels.php` не объявлено. Приватность обеспечивается тем, что событие копируется в личный канал каждого участника (см. 17.6), а не подпиской на общий канал диалога.
2. **`activity` в `channels.php` отсутствует** — публичные каналы не проходят авторизацию, имя задано константой `ActivityRecorded::CHANNEL = 'activity'`.
3. Канал `online` отдаёт `username` всем подписчикам — это осознанно (ник и так виден в профилях), но список онлайна фактически публичен внутри авторизованной части сайта.

### 17.4. Модель чата: три вида бесед

`Conversation` (`backend/app/Domains/Chat/Models/Conversation.php`) различает типы строкой, а не enum: миграция `2026_11_06_100000_chat_groups_gifts_voice.php` перевела `enum('direct','clan_message')` в `string(20)`, потому что значение `group` в enum не влезало.

| Тип | Как создаётся | Участники | Особенности |
|---|---|---|---|
| `direct` | `POST /api/chat/start-direct` → `ChatService::startDirect()` → `Conversation::findOrCreateDirect()` | двое, оба `ConversationParticipant` через `firstOrCreate` | пара нормализуется: `user_min_id = min(a,b)`, `user_max_id = max(a,b)`, на пару стоит `unique(['user_min_id','user_max_id'])` — второго диалога между теми же людьми не будет |
| `clan_message` | `POST /api/chat/start-clan` → `ChatService::startClan()` | автор обращения + `leader`/`officer` клана на момент создания | `unique(['clan_id','author_id'])` — одно обращение на пару «клан + автор»; состав участников фиксируется при создании и позже не пересчитывается |
| `group` | `POST /api/chat/groups` → `ChatGroupService::create()` | создатель + приглашённые друзья, максимум 20 | `owner_id`, `title` (2–48 символов после схлопывания пробелов) |

Правила групповых бесед (`ChatGroupService`) — это единственное место, где чат ограничивает социальный граф:

- приглашать можно **только принятых друзей**: `friendship.status = 'accepted'`; любой чужой id в списке → 422 «В беседу можно звать только друзей»;
- `MAX_MEMBERS = 20`, проверка и при создании (`count($userIds) + 1 > 20`), и при добавлении (`count($present) + count($new) > 20`);
- добавлять участников может любой участник беседы (в контроллере только `authorize('send')` = «я участник»);
- исключать — только `owner_id`; выйти самому может любой;
- переименовывать — только `owner_id`;
- если создатель ушёл, `owner_id` переходит к участнику с минимальным `id` (кто дольше в беседе); если ушёл последний — беседа удаляется вместе с сообщениями (`cascadeOnDelete`), контроллер возвращает `{'ok': true, 'conversation': null}`;
- каждое изменение пишет служебное сообщение `kind = 'system'` с `meta.action`: `created`, `added`, `left`, `removed`, `renamed`, `meta.target_ids`.

Личный диалог не показывается в списке, пока в нём нет ни одного сообщения: `listConversations()` фильтрует `type != 'direct' OR has('messages')`. Это лечит «Новый диалог» без единой строки у собеседника, который создавался при каждом открытии чата с игроком.

### 17.5. Путь сообщения: от нажатия до доставки

Ниже — полная цепочка для обычного текстового сообщения, с файлами и функциями.

1. **Ввод.** `frontend/src/views/chat/Messages.vue`: `body` (ref), `pendingAttachments`, `replyTo`. Ввод в поле вызывает `onBodyInput()` → `notifyTyping()` (не чаще `TYPING_SEND_INTERVAL_MS = 2500` мс) и отложенное сохранение черновика (400 мс) в `localStorage` по каждому диалогу.
2. **Отправка.** `sendMessage()` оптимистично очищает поле, обнуляет `replyTo` и `pendingAttachments`, сохраняет бэкап для отката при ошибке, вызывает `chatApi.send(id, text, replyId, attachmentIds)`.
3. **HTTP.** `POST /api/chat/conversations/{conversation}/messages`, тело `{body, reply_to_id, attachments: [id…]}`. Маршрут только под `auth:sanctum`, **без throttle**.
4. **Валидация** (`SendMessageRequest`): `body` — `nullable|string|max:5000`, `reply_to_id` — `exists:messages,id`, `attachments` — массив до 10, каждый `exists:message_attachments,id`.
5. **Право.** `$this->authorize('send', $conversation)` → `ConversationPolicy::send` → существует ли строка в `conversation_participants` для этой пары.
6. **Сервис.** `ChatService::send()` режет пробелы, оставляет только свои и ещё не привязанные вложения (`where('user_id',$me->id)->whereNull('message_id')`), падает 422 на пустое тело без вложений, проверяет, что цель ответа — из этого же диалога, и вызывает `StickerService::guard()` (нельзя отправить стикер из некупленного набора, обход через `forwarded_from_user_id` закрыт).
7. **Запись.** Одна транзакция: `insert` в `messages`, `update message_attachments.message_id`, `touchAfterWrite()` — `conversations.last_message_at = now()`, автору сразу `message_reads(read_at = now())`, `conversation_participants.last_read_at = now()`.
8. **Перечитывание.** `reload()`: `fresh()` + `MESSAGE_RELATIONS` (автор с косметикой, `reads`, `replyTo.user`, `replyTo.attachments`, `forwardedFrom`, `attachments`, `reactions`) + `ChatCardService::attach()` — ссылки на игрока/клан/питомца/лот превращаются в карточки (максимум 3 на сообщение).
9. **Ответ и рассылка.** Контроллер отдаёт `201 {message: MessageResource}` и сразу зовёт `SafeBroadcast::send(new MessageSent($message), toOthers: true)`.

```php
// backend/app/Domains/Chat/Controllers/Api/ChatController.php, 98–110
public function send(SendMessageRequest $request, Conversation $conversation): JsonResponse
{
    $this->authorize('send', $conversation);

    $message = $this->chat->send(
        conversation: $conversation,
        me: $request->user(),
        body: $request->input('body'),
        replyToId: $request->filled('reply_to_id') ? $request->integer('reply_to_id') : null,
        attachmentIds: $request->input('attachments', []),
    );

    SafeBroadcast::send(new MessageSent($message), toOthers: true);
```

```php
// backend/app/Domains/Chat/Services/ChatService.php, 297–310
$message = DB::transaction(function () use ($conversation, $me, $body, $replyToId, $attachmentIds) {
    $message = Message::create([
        'conversation_id' => $conversation->id,
        'user_id' => $me->id,
        'reply_to_id' => $replyToId,
        'body' => $body,
    ]);

    $this->attachFiles($message, $attachmentIds);

    $this->touchAfterWrite($conversation, $message, $me);

    return $message;
});
```

10. **Reverb.** `MessageSent::broadcastOn()` строит по приватному каналу на каждого участника, кроме автора. Автор своё сообщение по сокету не получает — его интерфейс обновляется ответом HTTP.
11. **Другие вкладки автора.** `toOthers()` добавляет заголовок `X-Socket-ID`, и Reverb не доставляет событие той вкладке, которая инициировала запрос; остальные вкладки того же игрока событие получают.
12. **Клиент.** `useRealtimeMessages` (один на приложение) ловит `.message.sent`, кладёт сообщение в `latestMessage`; страница через `watch(latestMessage)` вызывает `mergeMessages()`, играет звук, если автор не я, гасит «печатает», поднимает диалог наверх списка, а если это другой диалог — увеличивает `unread_count` и общий `chatUnread`.

```php
// backend/app/Domains/Chat/Events/MessageSent.php, 25–38
public function broadcastOn(): array
{
    $channels = [];

    $this->message->conversation
        ->participants()
        ->where('user_id', '!=', $this->message->user_id)
        ->pluck('user_id')
        ->each(function ($userId) use (&$channels) {
            $channels[] = new PrivateChannel('App.Models.User.' . $userId);
        });

    return $channels;
}
```

Событие — `message.sent`, payload — `{message: <MessageResource>}`. Важная деталь: `broadcastWith()` собирает payload **тем же** `MessageResource`, что и API, и принудительно добавляет `reads: []`, потому что страница ждёт список, а не отсутствие ключа (раньше массив собирался вручную и расходился с ресурсом — галочка прочтения на сообщении из сокета не вставала).

**Три пути одного сообщения.** На клиенте одно и то же сообщение может прийти ответом на отправку, по сокету и запасным опросом. Все три пути идут через `mergeMessages()` (`frontend/src/utils/chatMessages.js`): дедупликация по `id`, сортировка по возрастанию `id` только если новое вставилось не в конец, известное сообщение не перезаписывается (у него могли появиться локальные отметки прочтения).

**Запасной опрос.** `useMessagePolling` работает только с открытым и загруженным диалогом в видимой вкладке: `GET /chat/conversations/{id}?after_id={newest}&limit=50&mark_read=0&messages_only=1`. В режиме `messages_only` сервер после проверки доступа отдаёт историю без повторной загрузки состава диалога и закрепа. Интервал — 2 с, при подключённом сокете — не чаще одного запроса за 15 с. При открытии выполняется один запрос истории; опрос не дублирует его. При возвращении во вкладку сверка запускается сразу. Если `has_more=true`, клиент последовательно получает до пяти страниц за один проход, используя курсор каждой страницы. Одновременно выполняется не больше одного запроса опроса. Ответ отвергается после смены диалога или ухода со страницы, в том числе при переходе A → B → A.

**Переключение во время отправки.** Отправка фиксирует исходный `conversation_id`. Поздний ответ обновляет только эту переписку и её превью. При ошибке текст возвращается в черновик исходного диалога, не затирая новый текст; подготовленные вложения разделены по диалогам на время открытия страницы. Кнопка Enter не отправляет повторно, пока идёт отправка или загрузка вложений; подтверждение ввода через IME не отправляет сообщение.

**Поиск и правка в мессенджере.** Поиск людей встроен в левую панель; поиск текста открывается лупой в шапке текущего диалога и вызывает существующий `searchMessages`. Счётчик запросов отбрасывает устаревшие ответы после смены запроса, режима или диалога. Редактирование использует общее поле ввода через `composerText`, но отдельный `editingBody`: обычный черновик не подменяется. Enter сохраняет через `updateMessage`, Esc отменяет; при ошибке текст правки остаётся в поле. Сохранение блокирует повторный запрос и не завершает редактирование другого сообщения при позднем ответе.


### 17.6. Четыре события чата

| Событие | Класс | Канал | Кому | Payload |
|---|---|---|---|---|
| `message.sent` | `MessageSent` | private `App.Models.User.{id}` | все участники, кроме автора | `{message}` — полный `MessageResource` + `reads` |
| `messages.read` | `MessagesRead` | private, по каналу на участника | все участники, кроме читателя | `{conversation_id, reader:{id,username,avatar_url}, read_at}` |
| `user.typing` | `UserTyping` | private, по каналу на участника | все участники, кроме печатающего | `{conversation_id, user:{id,username,avatar_url}}` |
| `conversation.changed` | `ConversationChanged` | private, по каналу на участника + `extraUserIds` | все участники и явно указанные | `{conversation_id, kind, …data}` |

`ConversationChanged.kind` — пять значений, и каждое обрабатывается отдельной веткой `switch` в `Messages.vue`: `message.updated` (заменить сообщение), `message.deleted` (убрать и подставить новый `last_message` в превью), `reactions` (перерисовать реакции), `pinned` (обновить плашку закрепа), `conversation` (новый состав/название; если меня в списке участников больше нет — убрать беседу).

`extraUserIds` нужен ровно для одного случая: исключённый участник уже удалён из `conversation_participants`, поэтому обычная выборка его не вернёт, а сообщить ему надо — иначе беседа висит в списке до перезагрузки.

**Рассылка не роняет запрос.** Все вызовы идут через `SafeBroadcast`:

```php
// backend/app/Support/Broadcasting/SafeBroadcast.php, 17–31
public static function send(object $event, bool $toOthers = false): void
{
    try {
        $pending = broadcast($event);

        if ($toOthers) {
            $pending->toOthers();
        }

        // PendingBroadcast рассылает в деструкторе — вызываем его внутри try
        unset($pending);
    } catch (Throwable $e) {
        Log::warning('Broadcast failed: '.$e->getMessage(), ['event' => $event::class]);
    }
}
```

Логика: данные уже сохранены, и если Reverb лежит, клиент всё равно получает `201`, а собеседник подтянет сообщение опросом. Без этого пользователь видел 500 и при повторной отправке плодил дубли.

**Почему `ShouldBroadcastNow`, а не очередь.** Прямое следствие в тестах `MessageBroadcastTest`: раньше рассылка уходила в `jobs`, без воркера задачи копились (в базе накопилось 348), и собеседник видел сообщение только после обновления страницы. Тест `test_sending_message_does_not_queue_a_job` проверяет, что после отправки `count(jobs) === 0`.

### 17.7. Непрочитанные и прочтения

Прочтение — отдельная таблица `message_reads` (по строке на пару «сообщение + читатель»), а не флаг на сообщении. Это позволяет считать непрочитанные для каждого участника независимо и отдавать список читателей для галочек в групповой беседе.

| Действие | Где | Механика |
|---|---|---|
| Список диалогов с непрочитанными | `ChatService::listConversations()` | один агрегирующий запрос на все диалоги: `count(*)` по сообщениям, где `user_id != me` и нет `reads` с моим `user_id`; раньше был N+1 |
| Общий счётчик | `ChatService::unreadCount()` | тот же `unreadQuery()` + `whereIn` по моим диалогам |
| Открытие диалога | `GET /chat/conversations/{id}` → `history(markRead: true)` | перед отметкой запоминается `first_unread_id` (минимум `id` среди непрочитанных) — по нему страница рисует разделитель «Новые сообщения» |
| Отметить диалог | `POST /chat/conversations/{id}/read` | `insertOrIgnore` пачкой по всем непрочитанным + `participants.last_read_at = now()` |
| Отметить одно | `POST /chat/messages/{id}/read` | `firstOrCreate`, своё сообщение игнорируется |

После любой отметки сервер шлёт `MessagesRead::forConversation()` — всем остальным участникам. Событие уходит **всем**, а не только авторам прочитанных сообщений: иначе в диалоге без сообщений от собеседника события не было бы вовсе. Клиент сам решает, что пометить, и складывает `read_at` в `lastReadAt` по паре «диалог + читатель».

Клиентская отметка отложенная: `markActiveRead()` ставит таймер 250 мс; если вкладка скрыта, отметка откладывается до `visibilitychange`. Это защита от «прочитал, проскроллив на бегу» и от лишних запросов при быстром переключении диалогов. При открытии диалога дополнительно запрашивается `GET /chat/unread-count`, чтобы бейдж в шапке совпал с реальностью.

### 17.8. Правка, удаление, пересылка, реакции, закреп

| Операция | Право | Ограничения в коде |
|---|---|---|
| Редактирование | `MessagePolicy::update` — только автор | не позже `abs(created_at->diffInHours(now())) > 24` → 422; нельзя править `kind != 'text'`; нельзя, если тело совпадает с меткой стикера `[sticker:…]` (иначе правка текста обходила бы покупку набора); пустое тело допустимо только при наличии вложений; стикер-паттерн снова проверяется `StickerService::guard`; ставится `edited_at` |
| Удаление | `MessagePolicy::delete` — автор **или** `isModerator()` (роли `moderator`/`admin`) | удаление физическое (soft deletes у модели нет); после удаления `last_message_at` пересчитывается по `max(created_at)` оставшихся, иначе диалог подскакивал наверх; собеседникам уходит `conversation.changed` с `kind: message.deleted` и новым `last_message` |
| Пересылка | `MessagePolicy::forward` — участник диалога; плюс `authorize('send', $target)` | нельзя в тот же диалог; только `kind = 'text'` (подарок и служебная отметка — события своего диалога); вложения копируются физически новыми строками `message_attachments` (файл на диске переиспользуется по тому же `path`); `forwarded_from_user_id` = исходный автор или уже существующий источник пересылки |
| Реакции | `authorize('view', $message->conversation)` — любой участник | эмодзи только из `MessageReaction::EMOJI`: ❤️ 👍 😂 😮 😢 🔥 💀 👑; повторный клик снимает; `unique(message_id, user_id, emoji)`; throttle 60/мин |
| Закреп | `authorize('send', $conversation)` — любой участник | `message_id = null` открепляет; сообщение обязано быть из этого диалога (`findOrFail` с `where conversation_id`); хранится в `conversations.pinned_message_id` |

Реакции отдаются сгруппированно и **без привязки к получателю**: `{emoji, count, mine, user_ids}`. В событие кладётся `user_ids`, а «моя ли реакция» каждый клиент считает сам — иначе одно событие на всех врало бы про `mine`.

### 17.9. Вложения и голосовые

Загрузка двухшаговая: файл сначала живёт «про запас» (`message_id = null`) и привязывается при отправке.

| Параметр | Значение | Где |
|---|---|---|
| Сколько файлов за раз | `MAX_BATCH = 10` | `UploadAttachmentRequest` |
| Размер файла | 12 МБ (`MAX_KILOBYTES = 12288`) | там же |
| Разрешённые типы | `jpg,jpeg,png,webp,gif,mp4,webm,pdf,txt,md,zip,rar,7z,json` | там же |
| Куда кладётся | диск `local`, путь `chat/YYYY/MM/…` | `ChatService::uploadAttachment()` |
| Как отдаётся | через авторизованный `GET /api/chat/attachments/{id}/download` | `MessageAttachment::getUrlAttribute()` |
| Голосовое | до 120 с (`VOICE_MAX_SECONDS`), файл до 4 МБ, `mimetypes`: webm/ogg/mp4/m4a/aac/mpeg, путь `chat/voice/YYYY/MM/` | `ChatController::uploadVoice()`, `ChatService::uploadVoice()` |
| Проверка скачивания | `MessageAttachmentPolicy::download`: участник диалога; неотправленный файл — только загрузивший | политика применяется на `GET /chat/attachments/{id}/download` |
| Очистка | при удалении сообщения строки уходят каскадом, файлы на диске остаются | в коде нет задачи очистки |

Nginx закрывает прямую выдачу `/storage/chat/`. Изображения и голосовые открываются через тот же авторизованный маршрут, что и скачивание. Ответ запрещено кешировать в общих прокси.

Порядок загрузки пачки: `POST /chat/attachments` с `files[0..n]` (индексы обязательны — без них PHP собирает вложенные массивы и `files.*` не видит файлы), ответ содержит и `attachments` (весь список), и `attachment` (первый) для обратной совместимости.

### 17.10. Присутствие: два независимых источника

`PresenceService` складывает онлайн из двух источников и дополнительно помнит явно вышедших:

| Источник | Как работает | Окно |
|---|---|---|
| Presence-канал Reverb `online` | `markOnline()` при подписке, отметка живёт в кэше `presence:members` вместе с timestamp | запись считается устаревшей через `PRESENCE_TTL_SECONDS = 90` |
| `users.last_seen_at` | middleware `TouchLastSeen` пишет время не чаще раза в 20 с, без событий модели | `ONLINE_WINDOW_SECONDS = 60` |
| Явный выход | `markLeft()` убирает из `presence:members` и пишет в `presence:left` | из `presence:left` игрока исключают 60 с |

`markLeft()` существует потому, что одной активности мало: игрок, нажавший «Выйти», ещё минуту оставался онлайн, так как страница продолжала слать запросы от его имени. Теперь активность не возвращает его в список, пока запись о выходе свежая; при следующем `markOnline()` запись стирается.

Эндпоинты:

| Метод | Путь | Что делает |
|---|---|---|
| `GET` | `/api/chat/presence` | без параметров — все онлайн-ids; с `user_ids` (массив или строка через запятую) — только про запрошенных |
| `POST` | `/api/chat/presence/online` | `markOnline` + отдаёт свежий список |
| `POST` | `/api/chat/presence/offline` | `markLeft` |

На клиенте (`frontend/src/composables/chat/presence.js`) присутствие стартует на всё приложение сразу после авторизации (`startSitePresence` в `AppLayout`), а не только на странице чата — иначе собеседник на главной для канала не существовал. Ритмы: пульс `POST /presence/online` каждые 30 с (пропускается при скрытой вкладке), полный список `GET /presence` раз в 60 с, о собеседниках открытого диалога — раз в 15 с. Выход из канала (`leaving`) сразу убирает игрока из локального множества, а серверному списку про него не верят `LEFT_SUPPRESS_MS = 90_000` — ровно столько сервер в худшем случае держит отметку.

### 17.11. Права, лимиты и защита от флуда

Политики (`backend/app/Domains/Chat/Policies/`):

| Политика | Метод | Правило |
|---|---|---|
| `ConversationPolicy` | `view`, `send`, `markRead` | только участник (exists в `conversation_participants`) |
| `MessagePolicy` | `view`, `forward` | участник диалога сообщения |
| `MessagePolicy` | `update` | только автор |
| `MessagePolicy` | `delete` | автор или модератор |
| `MessageAttachmentPolicy` | `download` | участник диалога; неотправленный файл — только владелец |

Ограничения уровней валидации и сервисов:

| Что | Значение |
|---|---|
| Длина сообщения | 5 000 символов (`SendMessageRequest`, `UpdateMessageRequest`) |
| Вложений на сообщение | 10 |
| Страница истории | 40 по умолчанию, максимум 100 |
| Диалогов в списке | 50 |
| Участников в беседе | 20 |
| Название беседы | 2–48 символов |
| Голосовое | 120 с |
| Поиск по людям/кланам | от 2 символов, по 10 результатов |
| Поиск по сообщениям | от 2 символов, 40 результатов, `LIKE` с экранированием `!`, `%`, `_` |

Throttle по маршрутам (счётчик у каждого маршрута свой — `ThrottlePerRoute` подмешивает в ключ метод и URI):

| Маршрут | Лимит |
|---|---|
| `POST /chat/attachments` | 40/мин |
| `POST /chat/messages/{id}/reactions` | 60/мин |
| `POST /chat/conversations/{id}/gift` | 10/мин |
| `POST /chat/voice` | 30/мин |
| `POST /chat/groups` | 10/мин |
| `POST /chat/groups/{id}/members` | 30/мин |
| `PUT /chat/groups/{id}` | 20/мин |
| `DELETE /chat/groups/{id}/members/{user}` | без лимита |
| `POST /chat/conversations/{id}/messages` | **без лимита** |
| `PUT`/`DELETE /chat/messages/{id}` | без лимита |
| `POST /chat/conversations/{id}/typing` | без лимита на сервере; клиент шлёт не чаще 2,5 с |

То есть серверного антифлуда на отправку сообщений в коде нет: защита сводится к авторизации, лимиту длины, проверке вложений и клиентскому интервалу на «печатает». Отдельно стоит держать в голове несоответствие: `max_message_size` приложения Reverb — 10 000 байт, а текст сообщения — до 5 000 символов; для кириллицы это уже ~10 000 байт без JSON-обёртки и объекта автора. Проверки, что сериализованное событие укладывается в лимит, в коде нет — при превышении сработает только `SafeBroadcast` (запись в лог, сообщение сохранено, но не доставлено).

### 17.12. Уведомления

Хранилище — штатная таблица Laravel `notifications`: `uuid` первичный ключ, `type`, `morphs('notifiable')`, `data` (text, сериализованный массив), `read_at`, timestamps.

| Метод | Путь | Действие |
|---|---|---|
| `GET` | `/api/notifications` | `paginate(20)` + `unread_count` |
| `POST` | `/api/notifications/{id}/read` | `findOrFail` в пределах своих, `markAsRead()`, возвращает свежий `unread_count` |
| `POST` | `/api/notifications/read-all` | массовый `update(['read_at' => now()])` + `unsetRelation` для `notifications` и `unreadNotifications` |

`markAllAsRead` сделан запросом, а не коллекцией, специально: ленивая коллекция могла быть уже загружена, часть уведомлений оставалась непрочитанной, и бейдж не пропадал до перезагрузки.

Типы уведомлений (все — `via() = ['database']`, то есть только база, без почты и сокета):

| Домен | Класс | `data.type` |
|---|---|---|
| Друзья | `FriendRequestNotification` | `friend_request` |
| Друзья | `FriendAcceptedNotification` | `friend_accepted` |
| Тир-тесты | `TierTestRequestNotification` | `tier_test_request` |
| Тир-тесты | `TierTestCompletedNotification` | `tier_test_completed` |
| Тир-тесты | `TierTestAppealResolvedNotification` | `tier_test_appeal_resolved` |
| Кланы | `ClanApplicationNotification` | `clan_application` |
| Кланы | `ClanApplicationAcceptedNotification` | `clan_application_accepted` |
| Кланы | `ClanApplicationDeclinedNotification` | `clan_application_declined` |
| Кланы | `ClanWarNotification` | `clan_war_call`, `clan_war_challenge` |
| Турниры | `TournamentNotification` | `tournament_approved`, `tournament_rejected`, `tournament_won` |
| Форум | `ForumReplyNotification` | `forum_reply`, `forum_reply_to_you` |
| Бридж | `BridgeSubmissionNotification` | `bridge_submission` |
| Бридж | `BridgeTechniqueReviewedNotification` | `bridge_technique_reviewed` |
| Ачивки | `AchievementGrantedNotification` | `achievement_granted` |
| Модерация | `ModerationNotification` | `moderation_warning`, `report_resolved`, `announcement` |
| Поддержка | `SupportNotification` | `support_reply`, `support_player_reply` |
| Аккаунт | `VerifiedNotification` | `verified` |
| Почта | `VerifyEmailNotification`, `ResetPasswordNotification` | письма, не `database` |

Доставка в реальном времени: класс `NotificationCreated` (`ShouldBroadcastNow`, private `App.Models.User.{id}`, событие `notification.created`) **объявлен**, фронтенд на него подписан (`useRealtimeNotifications`, звук `notification`, инкремент счётчика), но в рабочем коде приложения событие **никто не диспатчит** — `new NotificationCreated` встречается только в `tests/Feature/BroadcastTest.php` и `tests/Feature/MessageBroadcastTest.php`. То есть в текущем коде уведомления доставляются только в базу, а счётчик в шапке обновляется запросом при загрузке страницы и ответами `unread_count`; мгновенного прихода по сокету нет.

Счётчик на клиенте один на приложение (module-level `ref` в `useRealtimeNotifications`): раньше `ref` создавался внутри функции, у шапки и страницы были разные счётчики, и «прочитать всё» на странице не сбрасывало бейдж.

### 17.13. Activity: лента «Сейчас на APEX»

Таблица `activities`: `id`, `type` (string 40, индекс), `actor_id` (nullable, `nullOnDelete`), `payload` (json), timestamps + индекс по `created_at`. `payload` — снимок на момент события: переименованный позже клан в ленте остаётся под старым именем.

| Тип | Источник события | `payload` |
|---|---|---|
| `tier.assigned` | `TierTest` created (ручной тест админа сразу `completed`) или updated с `wasChanged('status')` и `result_tier` | `{tier, score, mode}` |
| `clan.created` | `Clan` created | `{clan:{id,name,tag,color}}` |
| `clan_war.finished` | `ClanWar` updated, `status = completed` и `wasChanged('status')` | `{challenger, opponent, challenger_score, opponent_score, winner_clan_id, outcome}`, `actor = null` |
| `tournament.won` | `TournamentWin` created | `{tournament:{id,name}}` |
| `minecraft.linked` | `User` updated, `wasChanged('minecraft_linked_at')` и значение не null | `{nickname}` |
| `achievement.earned` | `AchievementService::grant()` вручную (ачивки выдаются через `attach()` без событий модели) | по домену ачивки |

```php
// backend/app/Domains/Activity/Services/ActivityFeed.php, 31–42
public function record(string $type, ?User $actor, array $payload = []): Activity
{
    $activity = Activity::create([
        'type' => $type,
        'actor_id' => $actor?->id,
        'payload' => $payload,
    ]);

    DB::afterCommit(fn () => $this->broadcast($activity));

    return $activity;
}
```

`afterCommit` — принципиально: запись идёт в транзакции действия, и если действие откатилось, зрители не должны увидеть событие, которого не было. Ошибка рассылки только логируется (`Log::warning`) — лента не бизнес-логика.

Событие `ActivityRecorded` уходит в публичный канал:

```php
// backend/app/Domains/Activity/Events/ActivityRecorded.php, 29–37
public function broadcastOn(): array
{
    return [new Channel(self::CHANNEL)];
}

public function broadcastAs(): string
{
    return 'activity.recorded';
}
```

Подписка моделей — в `AppServiceProvider::registerActivityFeed()`: `TierTest::created/updated`, `Clan::created`, `ClanWar::updated`, `TournamentWin::created`, `User::updated`. Модели о ленте не знают — удалить ленту значит удалить один метод, а не править пять моделей.

HTTP: `GET /api/activity` — публичный, `limit` 1–50 (по умолчанию 20), курсор `before` (id), новые сверху. Фронтенд (`useActivityFeed`) берёт 8 событий, держит в памяти не больше 60, новые по сокету подсвечивает на 4 секунды, при пересоздании соединения (`onEchoReset`) переподписывается и делает `catchUp()` — добирает пропущенное. Индикатор «в эфире» — не состояние подписки, а `window.Echo.connector.pusher.connection.state`, опрашивается раз в 3 с.

### 17.14. Мост к Minecraft-серверу: привязка ника и вход

Это единственная часть системы, где сайт и игровой сервер действительно разговаривают.

**Идентификация сервера.** Один общий секрет: `config/services.php` → `minecraft.server_key` ← `MINECRAFT_SERVER_KEY`; плагин присылает его в заголовке `X-Minecraft-Server-Key`. Сравнение — постоянного времени, пустой ожидаемый ключ закрывает доступ полностью:

```php
// backend/app/Http/Middleware/EnsureMinecraftServer.php, 17–27
public function handle(Request $request, Closure $next): Response
{
    $expected = (string) config('services.minecraft.server_key');
    $given = (string) $request->header('X-Minecraft-Server-Key', '');

    if ($expected === '' || ! hash_equals($expected, $given)) {
        abort(403, 'Недоступно.');
    }

    return $next($request);
}
```

Группа `Route::middleware('minecraft.server')->prefix('minecraft')` вынесена из-под сессий: ходит плагин, не браузер. Отдельных ключей на сервер, списка серверов, ротации и подписи тела запроса в коде **нет** — один секрет на всё.

**Как привязывается ник.** История решения видна в миграциях: сначала (`2026_10_08_161952`) был одноразовый код из игры в таблице `minecraft_link_codes`, но код ничего не доказывал — его вводил кто угодно, и ник занимал тот, кто успел первым. Миграция `2026_10_08_162912` удалила таблицу кодов и сделала ник ключом привязки: игрок заявляет ник в профиле под своей сессией, ник уникален на сайте (`unique('minecraft_username')`), а плагин не пускает того, чей ник в игре не совпадает с заявленным.

| Поле `users` | Тип | Смысл |
|---|---|---|
| `minecraft_username` | string(32), unique, nullable | заявленный ник, ключ привязки |
| `minecraft_uuid` | string(36), unique, nullable | UUID; доверяем только при `online-mode=true`, поэтому при заявке ника сбрасывается в null и заполняется при первом входе |
| `minecraft_linked_at` | timestamp, nullable | когда заявлен; изменение этого поля — триггер события `minecraft.linked` в ленте |

Правила ника: `^[A-Za-z0-9_]{3,16}$` (константа `NICKNAME_PATTERN`), поиск аккаунта — `LOWER(minecraft_username) = ?`, потому что в Minecraft регистр не важен. Заявка чужого ника → 422 «Этот ник уже заявлен другим аккаунтом».

**Вход на сервер.** Плагин делает два запроса: сначала `resolve` (заявлен ли ник и чей), потом `login` (ник + пароль сайта). Пароль приходит по HTTPS, сверяется с хешем и нигде не сохраняется и не логируется.

```php
// backend/app/Domains/Minecraft/Services/MinecraftLinkService.php, фрагмент login()
$key = 'minecraft-auth:' . mb_strtolower($nickname);

if (RateLimiter::tooManyAttempts($key, self::MAX_ATTEMPTS)) {
    return ['ok' => false, 'reason' => 'throttled', 'attempts_left' => 0,
            'retry_after' => RateLimiter::availableIn($key), 'user' => null];
}

$user = $this->userByNickname($nickname);

// Хеш сверяем всегда, даже когда ник свободен: иначе по времени ответа
// можно было бы узнать, заявлен ник или нет.
$hash = $user?->password ?? $this->dummyHash();

if (! Hash::check($password, $hash) || ! $user) {
    RateLimiter::hit($key, self::DECAY_SECONDS);
    // …
}
```

Защита от подбора: `MAX_ATTEMPTS = 5`, `DECAY_SECONDS = 600`, ключ лимитера — нижний регистр ника. Защита от утечки через тайминг: при свободном нике всё равно сверяется bcrypt-хеш-заглушка (`Hash::make('apex-timing-equalizer')`, кэшируется в статике). Успешный вход очищает лимитер и, если плагин прислал `uuid` и он отличается, записывает его.

Контракт ответа `login`: `{ok, reason, attempts_left, retry_after, player?}`; `reason` ∈ `throttled` | `invalid` | `not_claimed`; HTTP 429 при блокировке, 401 при неверном пароле, 200 при успехе. `player` — `profilePayload`: `username`, `nickname`, `tier`, `tier_score`, `role`, `clan_tag`, `clan_color`, `avatar_url`, `bridge_rank{label,color}`.

**Админские операции** (тоже под секретом сервера, вызываются плагином): `admin/lookup` — на какой аккаунт заявлен ник (`account_id`, `uuid`, `claimed_at`), `admin/unlink` — освободить ник. Это нужно потому, что в offline-режиме доказать принадлежность ника нельзя и решение принимает админ.

Синхронизации игроков в обе стороны в коде **нет**: сервер не присылает список онлайн-игроков, сайт не пушит события в игру, периодической сверки ников нет. Всё общение — три запроса плагина к сайту (`resolve`, `login`, `profile`) и два админских.

Отдельно — скин. `MinecraftSkinService` не относится к плагину: сайт сам спрашивает Mojang (`api.mojang.com/users/profiles/minecraft/{nick}` → UUID, `sessionserver.mojang.com/session/minecraft/profile/{uuid}` → подписанный `textures`), скачивает PNG **только** с `textures.minecraft.net`, проверяет, что это PNG 64×64 или 64×32, и кладёт на диск `local` в `minecraft-skins/{uuid}.png`. Кэш: метаданные скина 6 ч, UUID ника 24 ч, «такого ника нет» 1 ч. Свой скин игрока (`custom-skins/{id}.png`) важнее скина из Minecraft. Отдача — `GET /api/players/{user}/skin` с заголовком `X-Skin-Model: classic|slim` (и `Access-Control-Expose-Headers`), кэш 3600 с.

**Защита входа после восстановления ApexAuth (18.11.2026)**

`ApexAuth` загружается на стадии `STARTUP`. В `AsyncPlayerPreLoginEvent` допускаются только ники `[A-Za-z0-9_]{3,16}`, уже заявленные аккаунтом сайта. Ответ `claimed=false`, ошибка HTTPS или непригодный конфиг закрывают вход до появления игрока в мире. Регистрация и привязка ника выполняются сначала на сайте. Существующий пароль сайта и ограниченная по времени/IP сессия продолжают проверяться после допуска.

Успешная предварительная проверка создаёт одноразовый допуск по UUID на 60 секунд. `PlayerLoginEvent` потребляет его: соединение, начавшееся до регистрации обработчиков, устаревший или повторно использованный допуск отклоняются. При отсутствующей сессии игровые действия также запрещены; до входа блокируются команды, чат, подбор и перемещение предметов, урон и чужие телепорты. Перехваченная строка чата очищается до последующих обработчиков.

WindSpigot отклоняет повторное подключение в `PlayerList.attemptLogin`, если UUID или ник без учёта регистра уже заняты активным игроком. Обычный вход работает после того, как сервер освободит предыдущую сессию. Патч ядра собирается из `ops/minecraft/windspigot-active-login`.

Неправильный конфиг оставляет обработчики запрета включёнными. При выключении ApexAuth подключённые игроки отключаются. Независимый `AdmissionGuard` в `ApexTierTests` отклоняет вход, если ApexAuth отсутствует или выключен. Эта дополнительная защита требует установленного и работающего ApexTierTests.

**Камера и команды входа (08.12.2026, ApexAuth 1.0.1).** Начиная с ApexAuth 1.0.2, телепорт на спавн
однократно прибавляет 180° к yaw игрока и сохраняет pitch. При отмене движения до авторизации изменяется
исходный объект Location from: координаты заморозки и текущие углы из to.
Это важно для WindSpigot 1.8: ядро отправляет коррекцию именно из исходного
from, а не из заменённого setFrom. Отложенного телепорта, возвращающего старый
угол, больше нет. Чистый поворот разрешён; после входа движение не блокируется.

`/login <пароль>` зарегистрирован в ApexAuth; `/apexauth:login` также допустим.
`/l <пароль>` перехватывается только до авторизации в PlayerCommandPreprocessEvent
на LOWEST. Глобальный алиас l не регистрируется: после входа bare `/l` остаётся
алиасом `/leave` игрового плагина. До входа `/l` без пароля показывает подсказку,
`/leave` и прочие команды блокируются. После входа `/login` и случайный `/l пароль`
сообщают, что игрок уже вошёл, не отправляя пароль в API/игровую команду.
Ввод пароля через обычный чат остаётся выключенным: строка очищается и выводится
подсказка команды. Командная строка очищается после перехвата.

WindSpigot записывает raw-команду до события Bukkit. SensitiveCommandFilter
подключается к Log4j LoggerConfig и исключает записи `issued server command`
для точных `/login`, `/apexauth:login`, `/l` (любой регистр), не трогая `/leave`,
`/list`, `/lobby` и остальной журнал. Фильтр снимается при выключении плагина.
Пароль передаётся существующему HTTPS API и не сохраняется новой логикой.

Патч собирается `minecraft-plugin/tests/build-login-patch.sh` поверх установленного
JAR: заменены только AuthManager, AuthListeners, ApexAuthPlugin и plugin.yml,
добавлен SensitiveCommandFilter. Остальные классы/ресурсы, включая ApiClient,
AdmissionGuard-контракт и хранилище сессий, сохраняются. LoginChecks проверяет
23 сценария камеры/маршрутизации, AdmissionChecks — 30 проверок допуска. Тест
`tests/run-login-server.py` поднимает изолированный WindSpigot и локальный HTTPS
API с четырьмя клиентами protocol 47. Проверяются движение с поворотом до входа,
угол камеры после успешного входа, полная/короткая/namespaced команда, неверный
пароль, блокировка чата, сохранение alias leave и отсутствие тестовых паролей
в консольном журнале. Производственные аккаунты/пароли в тест не попадают.

Файловый менеджер `backend/deploy/game-server/apex-files.sh` запрещает `trash`, `mv` и `put-new` для `plugins/ApexAuth.jar`; удаление и перенос его родительских каталогов тоже запрещены. Возвращается `protected-auth`. Плановая замена авторизации выполняется через SSH при остановленном сервере с резервной копией.

Проверки: `minecraft-plugin/tests/run-admission.sh` проверяет обработчики с Bukkit API 1.8.8 и JAR дополнительной защиты; `tests/test_panel_guard.py` проверяет файловые запреты в отдельном временном каталоге. На сервере дополнительно проверен реальный протокол 47: кириллический и незаявленный латинский ники получают LOGIN disconnect до входа в мир.

### 17.15. Статус сервера: Server List Ping вместо плагина

Онлайн, число игроков и версия берутся не от плагина, а тем же запросом, который делает клиент игры в список серверов. Плагин для этого не нужен:

```php
// backend/app/Domains/Minecraft/Services/MinecraftStatusService.php, 66–72
// Handshake: версия протокола -1 (любая), адрес, порт, next state = 1 (status)
$handshake = "\x00" . $this->varInt(-1) . $this->string($host) . pack('n', $port) . $this->varInt(1);
fwrite($socket, $this->varInt(strlen($handshake)) . $handshake);

// Status request
fwrite($socket, "\x01\x00");
```

| Параметр | Значение |
|---|---|
| Таймаут соединения | `TIMEOUT = 2.0` с, `fsockopen` |
| Кэш успеха / отказа | 30 с / 15 с, ключ `minecraft:server-status` |
| Адрес в ответе | `minecraft.address` или `minecraft.host` |
| Поля ответа | `configured`, `online`, `address`, `players`, `max`, `version`, `motd` |
| MOTD | строка или дерево компонентов (`text` + `extra`), коды цвета `§x` вырезаются |
| Конфиг | `MINECRAFT_SERVER_HOST`, `MINECRAFT_SERVER_PORT` (25565), `MINECRAFT_SERVER_ADDRESS` |
| Эндпоинт | `GET /api/site/server-status`, публичный, throttle 60/мин |

Если `host` не задан — `configured: false`, `online: false`, без сетевых попыток. Список конкретных игроков онлайн сервер не отдаёт: только числа `players`/`max`.

### 17.16. Домен Bridge: заявки на виды бриджа

Раз уж название обманывает, разберём его полностью — это вторая по объёму часть «реального времени вокруг игры», хотя сокетов здесь нет вообще.

**Каталог.** `bridge_techniques` (`key` unique, `label`, `description`, `sort_order`, `is_active`) и `bridge_technique_variants` (`technique_id`, `key`, `label`, `is_special`, `sort_order`, `is_active`, `unique(technique_id,key)`). Каталог живёт в базе, а не в коде: виды добавляются куратором без выкладки. `key` генерируется из названия через `Str::slug($label,'_')` с суффиксом при коллизии.

**Заявка.** `user_bridge_techniques`: один вид — одна запись на игрока (`unique(user_id, technique_id)`), повторная подача перезаписывает её. Статусы: `declared` → `confirmed` | `rejected`. Оценки тестера: `stability`, `speed`, `difficulty` (0–100 каждая), `score` («владение видом», 0–10), `review_notes`, `reviewed_by`, `reviewed_at`, `variants` (json). Пересдача: подтверждённый вид можно подать снова с новым видео — статус остаётся `confirmed`, флаг `retake_pending` = true, прежняя оценка действует до решения тестера (подтверждение ставит новые оценки, отклонение оставляет старые). Пока пересдача ждёт проверки, вторую подать нельзя.

```php
// backend/app/Domains/Bridge/Services/BridgeService.php, фрагмент declare()
if ($uploadId !== null) {
    $upload = BridgeVideoUpload::query()
        ->where('uuid', $uploadId)
        ->where('user_id', $user->id)   // чужая загрузка не подойдёт
        ->first();

    if (! $upload) {
        $this->abortUnprocessable('Загрузка видео не найдена.');
    }

    if (! $upload->isCompleted()) {
        $this->abortUnprocessable('Видео ещё не догружено до конца.');
    }

    $videoPath = $upload->path;
}
```

Подтверждённую заявку нельзя ни переподать, ни отозвать: `withdraw()` и `declare()` падают 422. Отклонённую можно переподать — прошлые оценки при этом обнуляются, потому что видео новое. Набор подвидов нормализуется: остаются только id, принадлежащие этому виду (`normalizeVariants`), дубли убираются — чужой подвид из другого вида в заявку не попадёт.

**Видео.** Внешних хостингов больше нет: ролик грузится частями в закрытое хранилище `local`.

| Параметр | Значение | Где |
|---|---|---|
| Размер части | 4 МБ (`CHUNK_SIZE = 4194304`), переопределяется `BRIDGE_CHUNK_SIZE` | `BridgeVideoUpload`, `config/bridge.php` |
| Максимальный ролик | 300 МБ (`MAX_SIZE = 314572800`), `BRIDGE_MAX_VIDEO_SIZE` | там же |
| Разрешённые MIME | mp4, webm, quicktime, x-matroska, x-msvideo | `BridgeVideoService::ALLOWED_MIME` |
| Части | `bridge-chunks/{uuid}/{index}`, список принятых — в `received_chunks` (json) | повторная часть перезаписывается, это не ломает докачку |
| Сборка | потоком, `stream_copy_to_stream`, затем **сверка размера** с заявленным; при расхождении файл удаляется и 422 | `complete()` |
| Отдача | только по подписанной ссылке `URL::temporarySignedRoute('bridge.video', now()->addHours(3))`, TTL `BRIDGE_VIDEO_TTL_HOURS` | `BridgeSubmissionResource` |
| Удаление | после проверки тестером, при отзыве заявки, при удалении админом | `deleteFor()` |
| Уборка | `pruneStale()` — незавершённые загрузки старше суток | вызывается вне HTTP (команда/крон в коде не зарегистрирован) |

```php
// backend/app/Domains/Bridge/Services/BridgeVideoService.php, 161–172
for ($index = 0; $index < $upload->total_chunks; $index++) {
    $chunkPath = $this->disk()->path(self::CHUNK_DIR . '/' . $upload->uuid . '/' . $index);

    if (! is_file($chunkPath)) {
        $this->abortUnprocessable("Часть {$index} потерялась, загрузи ролик заново.");
    }

    $in = fopen($chunkPath, 'rb');

    stream_copy_to_stream($in, $out);
    fclose($in);
}
```

**Проверка.** Очередь — все заявки в статусе `declared`, свежие сверху по `updated_at`. При подтверждении обязательны все четыре оценки (`required_if:confirm,true`), тестер может поправить набор подвидов. При отклонении достаточно причины. В обоих случаях игроку уходит `BridgeTechniqueReviewedNotification`, а ролик удаляется. История проверок — `confirmed` + `rejected`, лимит 200, по `reviewed_at`.

**Звания и топ.** `bridge_ranks` (`key`, `label`, `color`, `sort_order`, `is_active`) — звание выдаёт тестер вручную, это не тир по очкам; хранится в `users.bridge_rank_id` + `bridge_rank_by` + `bridge_rank_at`, кэшируется навсегда (`bridge_ranks:by_id`, сброс по `saved`/`deleted`). Место в бридже считается запросом, без денормализации: `score = aspects_total * 1000 + confirmed_count`, где `aspects_total` — сумма трёх аспектов по подтверждённым видам, а `1000` — вес, заведомо больший любого реального числа видов. Раньше было наоборот, и игрок с 169 очками стоял выше игрока с 210. Из выборок исключаются `admin` и `moderator` (`scopeExcludeStaff`), тестеры и кураторы участвуют наравне с игроками. Очки рейтинга пересчитывает `RatingService` (в админских правках — сразу после изменения).

Флаг `users.bridge_primary` означает «бридж — основной режим игрока»: тогда на сайте вместо тира показывается звание бриджера. Его пересчитывает `RatingService` вместе с очками.

Замечание по маршрутам: метод `BridgeController::user()` (публичный профиль бриджера с подтверждёнными видами, сводкой и местом) в `routes/api.php` **не зарегистрирован** — публичного эндпоинта этого профиля в коде нет.

### 17.17. Схема таблиц и связей

```
users ──┬─< conversation_participants >── conversations ──< messages ──< message_reads
        │                                     │  │              ├──< message_attachments
        │                                     │  └─ pinned_message_id ──> messages
        │                                     └─ clan_id ──> clans
        ├─< message_reactions >── messages
        ├─< notifications (morphs notifiable)
        ├─< activities (actor_id, nullOnDelete)
        ├─< bridge_rank_id ──> bridge_ranks
        └─< user_bridge_techniques >── bridge_techniques ──< bridge_technique_variants
                                          bridge_video_uploads (uuid, user_id)
```

**conversations**

| Поле | Тип | Примечание |
|---|---|---|
| `id` | bigint PK | |
| `type` | string(20), default `direct` | было enum, расширено миграцией |
| `title` | string(64), nullable | только для `group` |
| `user_min_id`, `user_max_id` | FK users, nullable, cascade | `unique(min,max)` для `direct` |
| `clan_id`, `author_id` | FK clans/users, nullable, cascade | `unique(clan_id,author_id)` для `clan_message` |
| `owner_id` | FK users, nullable, `nullOnDelete` | создатель беседы |
| `pinned_message_id` | FK messages, nullable, `nullOnDelete` | закреп |
| `last_message_at` | timestamp, индекс | сортировка списка |

**conversation_participants**

| Поле | Тип | Примечание |
|---|---|---|
| `conversation_id`, `user_id` | FK, cascade | `unique(conversation_id,user_id)` |
| `last_read_at` | timestamp, nullable | индекс `(user_id,last_read_at)` |

**messages**

| Поле | Тип | Примечание |
|---|---|---|
| `conversation_id`, `user_id` | FK, cascade | |
| `reply_to_id` | bigint, nullable | без FK-констрейнта |
| `forwarded_from_user_id` | FK users, nullable, `nullOnDelete` | |
| `kind` | string(16), default `text` | `text` / `gift` / `system` |
| `body` | text, nullable | nullable с миграции вложений |
| `meta` | json, nullable | сумма подарка, `action`/`target_ids` у system |
| `edited_at` | timestamp, nullable | |
| индексы | `(conversation_id,created_at)`, `(conversation_id,id)`, `(user_id,created_at)` | |

**message_reads**: `message_id`, `user_id` (оба cascade), `read_at` (`useCurrent`), `unique(message_id,user_id)`, индекс `(user_id,read_at)`; `$timestamps = false`.

**message_attachments**: `message_id` (nullable — файл ещё не отправлен, cascade), `user_id` (cascade), `original_name`, `path`, `mime`, `size`, `is_image`, `is_voice`, `duration` (smallint, nullable), индексы `message_id` и `(user_id,message_id)`.

**message_reactions**: `message_id`, `user_id`, `emoji` (string 16), `unique(message_id,user_id,emoji)`.

**notifications**: `id` uuid PK, `type`, `morphs('notifiable')`, `data` text, `read_at`, timestamps.

**activities**: `type` (string 40, индекс), `actor_id` (nullable, `nullOnDelete`), `payload` json, индексы `type` и `created_at`.

**bridge_techniques**: `key` unique, `label`, `description`, `sort_order`, `is_active`.
**bridge_technique_variants**: `technique_id` (cascade), `key`, `label`, `is_special`, `sort_order`, `is_active`, `unique(technique_id,key)`.
**user_bridge_techniques**: `user_id`, `technique_id`, `status` enum(`declared`,`confirmed`,`rejected`), `video_url` (512, legacy), `video_path` (512), `variants` json, четыре оценки, `review_notes`, `reviewed_by` (`nullOnDelete`), `reviewed_at`, `unique(user_id,technique_id)`, индекс `(status,created_at)`.
**bridge_video_uploads**: `uuid` unique, `user_id` (cascade), `original_name`, `mime` (96), `size`, `total_chunks`, `received_chunks` json, `path` (512), `status` enum(`pending`,`completed`), индекс `(user_id,status)`.
**bridge_ranks**: `key` unique, `label`, `color` (default `#8b5cf6`), `sort_order`, `is_active`.

### 17.18. Все эндпоинты

**Чат** (все под `auth:sanctum`):

| Метод | Путь | Действие | Права | Лимит |
|---|---|---|---|---|
| GET | `/api/chat/conversations` | список диалогов + непрочитанные + онлайн участников | свои | — |
| GET | `/api/chat/conversations/{conversation}` | история, курсоры `before_id`/`after_id`, `limit`, `mark_read`, `messages_only` | участник (`view`) | limit ≤ 100 |
| GET | `/api/chat/search` | поиск игроков и кланов для нового диалога | авторизован | — |
| POST | `/api/chat/start-direct` | найти/создать личный диалог | авторизован | — |
| POST | `/api/chat/start-clan` | обращение к клану (автор + лидер/офицер) | авторизован | — |
| GET | `/api/chat/unread-count` | общий счётчик непрочитанных | свои | — |
| GET | `/api/chat/conversations/{conversation}/search` | поиск по тексту сообщений диалога | участник | — |
| POST | `/api/chat/conversations/{conversation}/messages` | отправить сообщение | участник (`send`) | нет |
| PUT | `/api/chat/messages/{message}` | правка своего сообщения (≤ 24 ч) | автор | нет |
| DELETE | `/api/chat/messages/{message}` | удалить сообщение | автор или модератор | нет |
| POST | `/api/chat/messages/{message}/forward` | переслать в другой диалог | участник источника + `send` в цель | нет |
| POST | `/api/chat/messages/{message}/reactions` | поставить/снять реакцию | участник диалога | 60/мин |
| POST | `/api/chat/messages/{message}/read` | отметить одно сообщение | участник | нет |
| POST | `/api/chat/conversations/{conversation}/read` | отметить диалог | участник | нет |
| POST | `/api/chat/conversations/{conversation}/typing` | «печатает» | участник | нет |
| POST | `/api/chat/conversations/{conversation}/pin` | закрепить/открепить | участник | нет |
| POST | `/api/chat/conversations/{conversation}/gift` | подарить монеты (`1…1 000 000`, подпись ≤ 200) | участник личного диалога | 10/мин |
| POST | `/api/chat/attachments` | загрузить файл(ы) «про запас» | авторизован | 40/мин |
| GET | `/api/chat/attachments/{attachment}/download` | скачать вложение | участник диалога | — |
| POST | `/api/chat/voice` | загрузить голосовое (≤ 120 с) | авторизован | 30/мин |
| POST | `/api/chat/groups` | создать беседу (≤ 20 человек, только друзья) | авторизован | 10/мин |
| POST | `/api/chat/groups/{conversation}/members` | добавить друзей | участник | 30/мин |
| DELETE | `/api/chat/groups/{conversation}/members/{user}` | исключить / выйти | создатель или сам | — |
| PUT | `/api/chat/groups/{conversation}` | переименовать | создатель | 20/мин |
| GET | `/api/chat/presence` | кто онлайн (все или `user_ids`) | авторизован | — |
| POST | `/api/chat/presence/online` | отметка входа / пульс | авторизован | — |
| POST | `/api/chat/presence/offline` | отметка выхода | авторизован | — |

**Уведомления и лента:**

| Метод | Путь | Действие | Права |
|---|---|---|---|
| GET | `/api/notifications` | список по 20 + `unread_count` | свои |
| POST | `/api/notifications/read-all` | прочитать всё | свои |
| POST | `/api/notifications/{id}/read` | прочитать одно | свои |
| GET | `/api/activity` | лента, `limit` 1–50, курсор `before` | публичный |

**Мост к Minecraft-серверу** (заголовок `X-Minecraft-Server-Key`):

| Метод | Путь | Действие | Ответ |
|---|---|---|---|
| POST | `/api/minecraft/nickname/resolve` | заявлен ли ник и чей | `{claimed, nickname, account_username}` |
| POST | `/api/minecraft/auth/login` | вход по нику и паролю сайта | `{ok, reason, attempts_left, retry_after, player?}`, 401/429 |
| POST | `/api/minecraft/profile` | данные игрока для игры | `{claimed, player}` или 404 |
| POST | `/api/minecraft/admin/lookup` | на какой аккаунт заявлен ник | `{claimed, nickname, account_username, account_id, uuid, claimed_at}` |
| POST | `/api/minecraft/admin/unlink` | освободить ник | `{ok, nickname}` |

**Привязка со стороны игрока** (под `auth:sanctum`):

| Метод | Путь | Действие |
|---|---|---|
| GET | `/api/players/me/minecraft/link` | состояние заявки |
| POST | `/api/players/me/minecraft/link` | заявить ник (3–16, `[A-Za-z0-9_]`) |
| DELETE | `/api/players/me/minecraft/link` | снять заявку |
| POST | `/api/players/me/skin` | свой скин PNG 64×64/64×32, ≤ 64 КБ, `model` = `classic`/`slim` (10/мин) |
| DELETE | `/api/players/me/skin` | вернуть скин из Minecraft (10/мин) |
| GET | `/api/players/{user}/skin` | PNG скина + `X-Skin-Model` (публичный, 60/мин) |
| GET | `/api/site/server-status` | статус сервера по SLP (публичный, 60/мин) |

**Bridge — игрок:**

| Метод | Путь | Действие | Права |
|---|---|---|---|
| GET | `/api/bridge/techniques` | каталог + мои заявки + сводка | авторизован |
| POST | `/api/bridge/techniques` | подать вид (`technique_id`, `upload_id`, `variants`) | авторизован |
| DELETE | `/api/bridge/submissions/{submission}` | отозвать заявку (кроме подтверждённой) | владелец |
| PUT | `/api/bridge/submissions/{submission}/variants` | включить/выключить подвиды | владелец или тестер |
| POST | `/api/bridge/uploads` | начать загрузку видео | авторизован |
| POST | `/api/bridge/uploads/{upload:uuid}/chunks` | принять часть | владелец загрузки |
| POST | `/api/bridge/uploads/{upload:uuid}/complete` | собрать файл | владелец загрузки |
| GET | `/api/bridge/videos/{submission}` | отдать видео | только подписанная ссылка (`signed`) |

**Bridge — тестер** (`role:bridge_tester,bridge_curator,admin`):

| Метод | Путь | Действие |
|---|---|---|
| GET | `/api/bridge-review/submissions` | очередь `declared` |
| POST | `/api/bridge-review/submissions/{submission}` | подтвердить (все оценки) или отклонить |
| GET | `/api/bridge-review/history` | история проверок (200) |
| GET | `/api/bridge-review/ranks` | звания |
| GET | `/api/bridge-review/players` | бриджеры с подтверждёнными видами (100) |
| POST | `/api/bridge-review/players/{user}/rank` | выдать/снять звание |

**Bridge — куратор** (`role:bridge_curator,admin`): `GET|POST /api/bridge-curator/techniques`, `PUT|DELETE /api/bridge-curator/techniques/{technique}`, `POST /api/bridge-curator/techniques/{technique}/variants`, `PUT|DELETE /api/bridge-curator/variants/{variant}`.

**Bridge — админ** (`role:admin`): `GET /api/admin/users/{user}/bridge`, `PUT /api/admin/bridge/submissions/{submission}`, `DELETE /api/admin/bridge/submissions/{submission}`. Правки пишутся в `ModerationLog` (`bridge.submission_updated`, `bridge.submission_deleted`) и пересчитывают рейтинг.

### 17.19. Чего в коде нет

- Каналов на диалог/беседу (`conversation.{id}`) — вся адресация через личные каналы.
- Подписки гостей на что-либо, кроме публичного `activity`; авторизация канала у гостя всегда провалится.
- Серверного throttle на отправку сообщений, правку и удаление.
- Rate limiting самого Reverb (по умолчанию `false`), ограничения числа соединений (`max_connections` пустой).
- Очереди для рассылки — все события `ShouldBroadcastNow`, синхронно в запросе.
- Диспатча `NotificationCreated` в рабочем коде — только тесты; realtime-уведомления фактически не доставляются.
- Клиентских событий (`whisper`): «печатает» идёт HTTP-запросом, хотя Reverb разрешает `accept_client_events_from: members`.
- Множественных Minecraft-серверов, отдельных ключей, ротации секрета, подписи тела запроса.
- Синхронизации игроков между сайтом и сервером в любую сторону; списка игроков онлайн (только числа из SLP).
- Периодической проверки, что заявленный ник всё ещё принадлежит игроку.
- E2E-шифрования, редактирования истории, мягкого удаления сообщений, восстановления удалённых.
- Задачи очистки файлов вложений с диска (строки удаляются каскадом, файлы остаются) и зарегистрированного расписания для `BridgeVideoService::pruneStale()`.


### 17.20. Игровой сервер: тир-тесты, BedWars, клановые войны

Эндпоинты под `minecraft.server` (заголовок `X-Minecraft-Server-Key`):

| Метод и путь | Назначение |
|---|---|
| `GET /api/minecraft/tier-tests?tester=ник` | заявки тестера (`pending`, `claimed`, `in_progress`); без `tester` - все |
| `POST /api/minecraft/tier-tests/{id}/invite` | `tester`, `kits[]`, `rounds`; свободную заявку закрепляет за тестером (`claim`), чужую в работе не трогает (422) |
| `POST /api/minecraft/tier-tests/{id}/finish` | `subject_wins`, `tester_wins`, `draws`, `games[]`; счёт дуэлей дописывается в `notes`, статус не меняется - тир тестер ставит по аспектам на сайте |
| `GET /api/minecraft/clan-wars?player=ник` | принятые войны клана для любого участника, допущенный состав и `my_side`. Необязательный `war` выбирает войну по ID. Старый запрос с `leader` используется лидерами и офицерами |
| `POST /api/minecraft/clan-wars/{war}/result` | Итоговый счёт и раунды. Для серии BedWars дополнительно передаются `roster`, `wins_to_finish` и `finish`. Состав и результат записываются вместе. Повтор того же отчёта подтверждается без второго начисления |

Плагины (исходники в `minecraft-*`, в git добавлены принудительно, jar не хранятся):

- `ApexTierTests` 2.0 (`minecraft-tiertest-plugin`): `/tiertest` - меню заявок, выбор режимов Alley и числа раундов на режим, кликабельное приглашение испытуемому (`/tiertest join`), дуэли тестер против испытуемого через Alley, отчёт на сайт. `/tier kits install` создаёт режимы NoDebuff, Classic, Gapple. Тир в чате и таблисте.
- `ApexClanWars` открывает принятую войну обычным участникам клана. BedWars стартует, когда готовы равные составы и наступило время войны. Арены допускаются через `/cwmap allow <арена>`. Нужны две команды, Red и Blue, точка зрителей и экспериментальный распределитель команд BedWars.
- Штаб КВ открывается через `/cw`. Составы, условия BedWars и готовность отображаются в меню. Объявление с кнопкой просмотра приходит в начале каждого раунда и при входе на сервер во время серии.
- При открытии принятой войны допущенным игроком в лобби и при подтверждении готовности `ApexClanWars` распускает его группу через `ApexParty`. Перед стартом он проверяет состав повторно, чтобы заново созданная группа не заблокировала вход на арену.
- Админ с правом `apexclanwars.admissions` выдаёт допуск командой `/cwadmin allow <КВ> <ник> <red|blue>`, просматривает его через `/cwadmin list <КВ>` и отзывает через `/cwadmin revoke <КВ> <ник>`. Red — вызвавший клан, blue — принявший. Нику нужна привязка к сайту. Гости отмечаются в сыгравшем составе, личные очки рейтинга за серию им не начисляются.
- Игровые команды `/cwadmin` и `/cwmap` открывают меню администрирования. В первом можно выбрать принятую КВ, назначить сторону игроку из онлайна или ввести ник офлайн-игрока в чат, посмотреть список допусков и подтвердить отзыв. Во втором есть фильтр одобренных арен, подтверждение изменения и защита карты действующей серии. Консольные подкоманды работают с прежними аргументами.
- Игровой API `POST /api/minecraft/clan-wars/{war}/admissions` принимает запрос от доверенного Minecraft-сервера с действием `allow`, `revoke` или `list`. Ключ конфигурации старых допусков участников `minecraft_clan_war_ready_overrides` продолжает читаться.
- Список бойцов закрепляется на всю серию. После раунда сервер дожидается восстановления карты и даёт 90 секунд на возвращение состава. Одинаковый отчёт о завершённой серии можно отправлять повторно. Неотправленные итоги сохраняются в `series-reports`.
- Слушатель ProtocolLib скрывает клиентский экран смерти в BedWars на короткое время автоматического возрождения. Состояние игрока, отсчёт возрождения и финальная смерть остаются в BedWars1058.
- BedWars: сторонний плагин BedWars1058 23.12.1 в режиме `SHARED`, арены 2 команды (`bw_frost`), 4 команды (`bw_aquarium`) и КВ (`bw_cw`, 50 игроков в команде) лежат в `minecraft-bedwars-setup`.

- `ApexTierTests` 2.1 добавляет класс `Integrations` (см. 17.21): итоги дуэлей, список онлайна, очередь выдач сайта и полёт в лобби.

- `ApexBedWarsGrimLatency` (`ops/minecraft/bedwars-grim-latency`) применяет отдельный профиль возврата позиции GrimAC для участников активных матчей BedWars. Пороги хранятся в `plugins/ApexBedWarsGrimLatency/config.yml`. Профиль меняет реакцию `Simulation`, `Knockback`, `TimerA` и `GroundSpoof` на накопленные отклонения, сохраняя регистрацию нарушений. После выхода из матча восстанавливаются настройки GrimAC сервера.

- `ops/minecraft/duel-arena-generation` собирает исправление Alley для `temporary_arena_world`. При создании временного мира `WorldCreator` выбирает `FLAT`, а пустые чанки по-прежнему создаёт `VoidChunkGenerator`. Это убирает расчёт обычных биомов при загрузке чанков копии арены. Очистка временной копии ставит её область в очередь FAWE без записи истории и принудительного сброса очереди в тике матча. При ошибке постановки используется исходная очистка Alley.

### 17.21. Интеграции сервера с сайтом: дуэли, лобби-магазин, онлайн

Код: `backend/app/Domains/Minecraft/` (`MinecraftIntegrationController`, `MinecraftStatsController`, `MinecraftDuelService`, `MinecraftGrantService`, модели `MinecraftDuel` и `MinecraftGrant`), миграции `2026_11_15_100000_create_minecraft_duels_and_grants` и `2026_11_15_100100_seed_lobby_perks`, фронтенд `frontend/src/views/minecraft/DuelsView.vue` (маршрут `/duels/:id?`).

**Эндпоинты под `minecraft.server`:**

| Метод и путь | Назначение |
|---|---|
| `POST /api/minecraft/duels` | итог дуэли: `match_key`, `kit`, `winner`, `loser` (разные), `duration_seconds` (0-86400), `ranked`. Повтор того же `match_key` ничего не дублирует (`firstOrCreate`). Ники сопоставляются с аккаунтами без учёта регистра; не привязанные ники сохраняются как имена |
| `GET /api/minecraft/grants` | до 20 ожидающих выдач: `id`, `player`, `commands[]` |
| `POST /api/minecraft/grants/{id}/ack` | `ok`, `error`. Успех - статус `done`; неудача увеличивает `attempts`, на 5-й (`MinecraftGrantService::MAX_ATTEMPTS`) статус `failed` |
| `POST /api/minecraft/presence` | `players[]` (до 500 ников) - кто на сервере; хранится в кэше `minecraft:online` 120 секунд |

**Публичные эндпоинты (throttle 60/мин):**

| Метод и путь | Ответ |
|---|---|
| `GET /api/players/{user}/duels?kit=&page=` | `player` (с флагом `online`), `stats` (итог и по режимам: матчи, победы, поражения, винрейт, секунды; в `total` ещё `streak` - положительная серия побед или отрицательная серия поражений по последним 50 матчам), `duels[]` (по 20 на страницу), `meta` |
| `GET /api/minecraft/clan-duels` | топ-20 кланов по победам их участников: победы, поражения, винрейт |
| `GET /api/minecraft/online` | число ников на сервере и игроки сайта среди них |

**API клиентского мода APEX** (`ModController`, `ModPlayerService`, без авторизации, только публичные данные: без почты, UUID и настроек):

| Метод и путь | Лимит | Ответ |
|---|---|---|
| `GET /api/mod/player/{query}` | 30/мин | `player`: `username`, `minecraft_username`, `tier`, `tier_score`, `tier_color`, `badge` (`type` tier/bridge, `label`, `short`, `color`), `profile_url`, `visible`, `aspects[]`, `bridge` (виды и сумма), `clan` (`name`, `tag`, `role`, `title`), `friends_count`, `achievements_count`. Поиск без учёта регистра сначала по `minecraft_username`, потом по `username`; забаненные - 404. Закрытый профиль (`profile_visibility` не `public`): только тир, звание и ссылка, остальные поля `null` |
| `POST /api/mod/tiers` `{nicks: [..]}` | 60/мин | до 60 ников, ищет только по нику Minecraft; `players[]` с `nick` и `badge` (найденные) |

Ответы кэшируются на 60 секунд (`ModPlayerService::CACHE_TTL`), включая «не найден» для пакета. Палитра тиров продублирована в `ModPlayerService::TIER_COLORS` и должна совпадать с `useTier.js`; сокращение звания (`BRIDGE ПРОФИ` -> `B.P`) - порт `shortRankLabel` из `playerStyling.js`. Исходники мода: `minecraft-mod/`.

Клановая статистика считается из `minecraft_duels` через `clan_members` (сейчашний состав клана), отдельной таблицы нет.

**Таблицы.** `minecraft_duels` (`match_key` unique, `kit`, `winner_name`, `loser_name`, `winner_user_id`, `loser_user_id` с `nullOnDelete`, `duration_seconds`, `ranked`, `played_at`; индексы по киту, именам и парам игрок + дата). `minecraft_grants` (`user_id`, `shop_item_id`, `minecraft_username`, `commands` json, `status` pending/done/failed, `attempts`, `error`, `delivered_at`).

**Лобби-магазин.** Тип предмета `ShopItem::TYPE_LOBBY_PERK` (`lobby_perk`), вкладка «Лобби сервера». Команды лежат в `metadata.commands` с подстановкой `{player}`. `ShopService::purchase` до списания монет вызывает `MinecraftGrantService::assertCanReceive` (нужен привязанный ник, иначе 422 и монеты целы), после списания в той же транзакции кладёт выдачу в очередь. Принимаются только команды, начинающиеся с `lp `, ник проверяется по `^[A-Za-z0-9_]{3,16}$`. Предмет покупается один раз (не `is_repeatable`).

Товары из миграции:

| slug | Название | Цена, ApexCoin | Команда |
|---|---|---|---|
| `lobby-fly` | Полёт в лобби | 1500 | `permission set apex.lobby.fly true` |
| `lobby-prefix-star` | Префикс ★ | 600 | `meta setprefix 100 &e★&r ` |
| `lobby-prefix-apex` | Префикс [APEX] | 1200 | `meta setprefix 100 &5[APEX]&r ` |
| `lobby-prefix-legend` | Префикс [Легенда] | 3000 | `meta setprefix 100 &6[Легенда]&r ` |

**Плагин (`Integrations`, раз в секунду в основном потоке):**

- дуэли: слежение за матчами Alley (`DefaultMatch`, 2 участника по 1 игроку); когда матч исчез из `MatchService.getMatches()` и у него был `getWinner()`, итог уходит на сайт асинхронно; при ошибке отправка повторяется каждые 30 секунд с тем же `match_key`. Матчи без победителя в историю не попадают;
- онлайн: раз в 30 секунд `POST /presence`;
- выдачи: раз в 15 секунд `GET /grants`, команды выполняются от консоли в основном потоке, затем `ack`;
- полёт: игрок с правом `apex.lobby.fly` может летать только в состоянии Alley `LOBBY`; в матче, ожидании и других состояниях полёт выключается. Креатив и наблюдатель не трогаются.

**Чего нет.** Префикс виден в чате только если чат-плагин читает мета LuckPerms; `ApexTierTests` их не подставляет. Командные матчи и FFA в историю не попадают. Фронтенд на вкладку профиля игрока ссылок не добавляет: страница открывается по `/duels` и `/duels/{id}`.

### Ранги сервера (LuckPerms)

Ранги — группы LuckPerms: VIP, MVP, MVP+, APEX, LEGEND выдаёт администратор из досье игрока («Ранги сервера»): на 7/30/90 дней, год или навсегда, можно продлить и снять. Тестер, Медиа и Модератор следуют за ролью на сайте: при смене роли ранг выдаётся и снимается сам (ранги, выданные админом вручную, роль не трогает). Каталог — ServerRankService::RANKS, таблица server_rank_grants. Выдача идёт очередью minecraft_grants командами lp user <ник> parent add|addtemp|remove <группа>; если ник ещё не привязан, ранг ждёт привязки. Команды для создания групп, весов и префиксов отдаёт GET /admin/server-ranks/setup (кнопка в окне рангов).

Builder назначается в досье, B.Curator следует за ролью куратора бриджа на сайте. Обе группы наследуют Legend, Builder также получает полёт в лобби. После подтверждения входа группы выдаются по UUID. При смене или отвязке ника группа снимается со старого UUID и после входа назначается подтверждённому UUID. Префиксы чата и таба берутся из каталога рангов сайта.


#### Проверка дистанции удара в WindSpigot

Для ударов между игроками ядро берёт луч от глаз атакующего до первого пересечения с хитбоксом цели. При включённой компенсации ядро сначала проверяет позицию из истории WindSpigot на момент RTT атакующего плюс 150 мс назад. Эти 150 мс соответствуют трём тикам интерполяции движений других игроков в клиенте Minecraft 1.8. Если исторический хитбокс вне дистанции, за преградой или вне луча, ядро проверяет актуальный хитбокс с теми же условиями. Проверка учитывает границу хитбокса клиента 1.8, преграду и заданный на сервере предел дистанции.

При серверном переносе игрока ядро очищает его историю позиций. Следующая проверка дистанции использует актуальный хитбокс, пока история не накопится заново.

Пакет атаки в Minecraft 1.8 может прийти до обновления направления взгляда. Для каждого проверяемого положения цели лучи оцениваются отдельно. Если оба направления взгляда пропустили конкретный хитбокс, ядро проверяет расстояние от глаз до ближайшей точки этого хитбокса и отсутствие блока на этом отрезке. Пересечение другого положения вне дистанции не отменяет допустимый удар. Проверка использует текущие блоки мира и историю позиций WindSpigot. Если к моменту обработки пакета атакующий уже мёртв, урон не наносится.

Патч собирается из проверенной базовой сборки WindSpigot 2.1.4 командой `ops/minecraft/windspigot-hit-reach/build.sh <исходный-jar> <новый-jar>`.

#### Сетевой тракт и состояние ProtocolSupport

В ядре проверка наличия ProtocolSupport не обращается к синхронизированному менеджеру плагинов на каждом пакете. CompatHacks хранит опубликованную через volatile ссылку на плагин и читает его isEnabled(). SimplePluginManager обновляет ссылку после штатной загрузки, включения, отключения и очистки плагинов. Это убирает ожидание монитора менеджера из кодирования, декодирования и сжатия пакетов. Патч: ops/minecraft/windspigot-protocol-cache/build.sh. Формат пакетов, дальность удара, компенсация позиций и проверки Grim не меняются.

#### Подготовка временных арен дуэлей

Alley создаёт temporary_arena_world с типом FLAT и настройками генератора 3;0;1;, сохраняя свой VoidChunkGenerator. Генератор по-прежнему возвращает пустые чанки и PLAINS; фиксированный тип убирает предварительный расчёт природных биомов цепочкой GenLayer. Изменение действует только на временный мир, который Alley пересоздаёт при запуске. Патч: ops/minecraft/duels-void-biomes/build.sh. Чтение схемы, вставка FAWE, освещение и телепортация этим патчем в фон не переносятся.

Числовая сортировка ролей в исходниках ApexTab подготовлена отдельно: OWNER, ADMIN, CURATOR, B.CURATOR, MODER, HELPER, MEDIA, TESTER, BUILDER, затем обычные игроки по тиру. На момент применения бюджета чанков действующий TAB на проде не перезагружался, и эта отдельная настройка сортировки не активировалась.

#### Бюджет чанков BedWars и малые наборы сущностей

Патч ops/minecraft/chunk-tracker-budget убирает принудительное закрепление 625 чанков спавна из InternalAdapter при запуске арены; настройки создания мира остаются штатными. В paper.yml на проде keep-spawn-loaded выключен. Для наборов до 64 сущностей MultithreadedEntityTracker использует обычный EntityTracker.updatePlayers вместе с отправкой накопленных пакетов. Для больших наборов сохраняется прежний пул потоков.

ApexBwChunkBudget подготавливает существующие чанки ожидания в радиусе дальности прорисовки мира, ограниченной 2–8 чанками; при отсчёте старта добавляет зоны появления команд. Чтение выполняет штатный асинхронный ChunkIOExecutor, одновременно допускаются две загрузки. На тик запланировано не более двух операций с бюджетом планирования 2 мс; отдельную нативную операцию этот лимит прервать не может. При выгрузке мира незавершённые запросы отменяются.

Очистка и снятие закрепления спавна касаются только пустых ожидающих арен. Чанки с сущностями и зоны ожидания, наблюдения, команд, магазинов, кроватей и генераторов сохраняются; играющие арены и другие миры не очищаются. Для проверенного запроса выгрузки временно разрешается локальная очередь ядра, после чего исходный флаг автоматической выгрузки немедленно восстанавливается. Заблокированные освещением запросы повторяются. Команда /bwchunks с правом apex.bwchunks.admin показывает очередь и счётчики.

Сборка поддерживает живую замену тел двух классов через ActivateBudget без перезапуска сервера и существующих плагинов. Состав полей и методов не меняется. При ошибке активация пытается восстановить исходные классы; исходные JAR остаются в резервной копии.

#### Архив реплеев BedWars

`/bwreplay` в главном лобби и лобби BedWars открывает записи игрока. Право `apex.bwreplay.admin` даёт доступ ко всем сохранённым матчам через `/bwreplay all` и к папкам серий через `/bwreplay cw`. Папка подписана номером КВ и тегами кланов, внутри раунды упорядочены по номеру. Архив хранит 40 последних записей. Список и мир подготавливаются вне основного потока, доступ проверяется при открытии и во время просмотра.

В лобби BedWars книгу реплеев можно открыть из седьмого слота хотбара. В просмотре хотбар содержит паузу, шаг ±10 секунд, шкалу времени, выбор игрока, скорость записи от 0,25× до 4×, скорость свободного полёта, следующую запись КВ и выход. В списке игроков ЛКМ переносит камеру к игроку, ПКМ включает вид от первого лица, Shift возвращает свободную камеру. Следующая запись КВ загружается без возврата в лобби.

Новые записи сохраняют положение активированного TNT, события взрывов и состояние команд. Скорборд показывает кровати, число оставшихся игроков после потери кровати и счёт КВ, когда в архиве есть предыдущие раунды. Перемотка восстанавливает состояние блоков и скорборда на выбранный момент. Старые записи сохраняют прежний набор событий.

Новые записи сохраняют идентификатор КВ, номер раунда и теги команд. Для старого формата подтверждённые раунды читаются из `ApexTierTests/bedwars-replays/clan-rounds.tsv`. При сохранении в запись попадает подписанный скин из кэша ApexSkins. Старые записи без текстуры используют тот же кэш при открытии. Если подписанной текстуры нет, клиент показывает стандартную модель.

### 17.22. FastBridge: настройки, история и приватные тренировки

`minecraft-tiertest-plugin`: `FastBridge` управляет сеансами и GUI,
`FbPerks` хранит профили и лимиты, `Replay` читает форматы v1/v2/v3/v4/v5.
Профили — `plugins/ApexTierTests/fastbridge-profiles.yml`, лимиты —
`fastbridge-perks.yml` (создаётся при первом старте; изменения применяются после
перезапуска). `fastbridge-stats.yml` и прежние рекорды не мигрируются и не удаляются.

| Ранг | Пресеты | Избранные | Обычные реплеи | Срок, дней | Строк истории |
| --- | ---: | ---: | ---: | ---: | ---: |
| Без ранга | 0 | 0 | 40 | 7 | 50 |
| VIP | 2 | 5 | 80 | 30 | 250 |
| MVP | 3 | 10 | 120 | 45 | 500 |
| MVP+ | 5 | 20 | 200 | 60 | 1000 |
| APEX | 8 | 30 | 300 | 90 | 1500 |
| LEGEND | 12 | 50 | 400 | 120 | 2000 |

Ранг определяется по `apex.donor.<rank>`; настраиваемые лимиты находятся в
`limits.<rank>`. Избранные и рекордные записи защищены дополнительно к обычному
лимиту. Очистка выполняется при сохранении следующего реплея игрока. Временной
лимит не распространяется на файлы, существовавшие до появления профилей;
для них сохраняется ограничение по количеству. После истечения ранга сохранённые
избранные не удаляются, но добавление сверх текущего лимита запрещено.

Пресет сохраняет дистанцию, материал, автоповтор и эффект. Имя — 1–16 символов
латиницы, цифр, `_` или `-`. Команды: `/fb preset save|load|delete <имя>`.
Загрузка требует действующего ранга, доступного слота и открытых предметов пресета.
Материал выбирается через `/fb shop` или `/fb block <id>`. Автоповтор переключается в меню. При
включении новая попытка начинается через 50 тиков после финиша.

История `/fb history` фиксирует финиш, падение, ручной сброс, смену карты/материала,
загрузку пресета, выход и ограничение длительности. Попытка существует с первого
поставленного блока; повторный cleanup не создаёт дубликат. Поля: время, карта,
исход, длительность, число блоков, дальность, пиковый КПС ЛКМ/ПКМ, приватность,
ссылка на реплей успешной попытки. История до обновления не восстанавливается из
агрегированных счётчиков. Для падений и сбросов сохраняется сводка, не полный реплей.

`/fb favorite last|<id>` переключает избранное только для собственного UUID.
ПКМ по записи в меню и звезда при просмотре делают то же. `/fb favorites` открывает
избранное; реплеи и история имеют страницы. Настройки доступны через звезду
в хотбаре тренировки и `/fb settings`.

Эффекты `/fb effect none|hearts|notes|sparks|flame|crown` открываются соответственно
без ранга, VIP, MVP, MVP+, APEX, LEGEND. Они состоят из пакетов частиц только для
финишировавшего игрока; урона и изменений мира нет. Доступ перепроверяется при
каждом финише, включая настройки, загруженные из старого пресета.

Существующие 16 общих дорожек сохраняются. Ещё четыре дорожки (индексы 16–19)
выделены под приватные тренировки и просмотр приватных записей. `/fb private`
доступна от APEX (`private-min-rank: 4`), `/fb public` возвращает на общую дорожку.
В приватной тренировке игроки взаимно скрываются, переходы на чужую дорожку и
телепортация туда блокируются; право персонала `apex.fastbridge.private.bypass`
разрешает модераторский доступ. При окончании ранга сеанс закрывается.
Приватные результаты сохраняются в личной истории и не попадают в общий рейтинг.
Собственные реплеи привязаны к UUID и доступны после окончания донатного ранга.
Чужие записи, включая приватные, может смотреть только группа LuckPerms
`bridge_curator` (B.Curator). Проверка действует для меню и запуска реплея по ID. Владелец записи не теряет текущую дорожку, если для просмотра нет свободного
места. Повторный вход в сохранённую точку мира без сеанса возвращает в хаб.

Компас в меню реплеев переключает сортировку: новые, старые, карта и результат.
В пределах карты время сортируется по возрастанию, дистанция — по убыванию.
Shift+ПКМ по своей записи открывает подтверждение удаления. Реплеи рекордов
защищены. Удаление освобождает место в избранном и сохраняет сводку попытки в истории.
Список использует индекс файлов по нику. Его строят при запуске и обновляют при
сохранении записи, ручном удалении и очистке старых файлов.

JSON v3 добавляет `private` и `material`, старые версии читаются как публичные
с песчаником. Имена новых записей содержат миллисекунды, старые имена поддержаны.
Запись JSON и профилей использует временный файл с атомарной заменой. Реплеи
пишет один последовательный executor; при остановке ждём завершения до 15 секунд.
Снимок избранного записывается сразу, история/настройки — каждые 600 тиков и при
остановке. Асинхронное открытие реплея проверяет актуальность запроса игрока.

Проверки: `bash minecraft-tiertest-plugin/test-fastbridge.sh`; интеграция на
отдельном WindSpigot с двумя клиентами — `SERVER_TEST=1 SERVER_JAR=/path/core.jar`
перед этой командой. Интеграционный тест использует только localhost:25595,
генерирует свой пустой мир, не подключается к API сайта и не ставится на прод.


#### Магазин FastBridge

`/fb shop` открывает выбор островов и материалов. Зимнее и пустынное оформление стоит по 350 AC. Тема меняет стартовый и финишный остров на всех обычных и диагональных дистанциях. Дистанция, подъём и положение золотой плиты сохраняются. Паркур использует собственные шаблоны. Выбранная тема записывается в реплей отдельно от дистанции. Старые реплеи платных 16-блочных карт воспроизводятся с прежней геометрией. Каталог из 21 платного материала стоит от 50 до 120 AC за разблокировку. Четыре базовых материала бесплатны. Ступеньки и полублоки работают с ванильной ориентацией и объединением. Такие попытки исключены из общего рейтинга.

Minecraft-плагин обращается к `POST /api/minecraft/fastbridge/shop` и `POST /api/minecraft/fastbridge/shop/purchase` за балансом и покупками привязанного аккаунта. Сервер проверяет авторизацию ApexAuth. Сайт сверяет ник и аккаунт, блокирует строку кошелька и создаёт одну операцию списания на игрока и предмет. Цены хранятся в `backend/config/fastbridge.php`.

#### Карты Ланикса и паркур

Режим собирает дорожки из ресурсов `fastbridge/lanix-*.blocks`. С земли мира
`pr_lobby` копируются только блоки выделенных островов и шести трасс. Обычные
острова стоят в 15 блоках друг от друга по осям. Сами острова занимают до 9
блоков по ширине, поэтому зазор составляет 6 блоков. Диагонали расположены
отдельным рядом с шагом 64 блока. Выход за боковую границу сбрасывает попытку.
NPC со скином игрока на стартовом острове открывает меню дистанций и вкладку «Movement паркур».
На старте отображается тройка лучших результатов текущей карты. Скорборд
показывает ники лидеров по результату и числу попыток этой карты за скользящие
24 часа. Grim отключается в мире `fastbridge`, а после выхода из мира разрешения
восстанавливаются. Ограничения трассы и паркура применяются плагином режима.

В подборе доступны трассы с подъёмом, шесть трасс Movement паркура и «Бесконечно».
Бесконечную можно открыть через `/fb map inf`. На ней засчитывается дальность
от пяти блоков при падении или при достижении предела 1500 блоков. Розовую шерсть игрок
ставит сам. На трассе паркура блоки крепятся к железу карты и к своим блокам текущей попытки.
На финишном острове можно строить до сброса. Постройки после финиша не входят
в результат. Лианы убираются при загрузке чанков и при установке шаблона.
При первом использовании дорожки после запуска очищается место старых карт.
Третий слот оставлен для ножниц при выборе шерсти или топора при выборе
досок. В наборах с песчаником и глиной слот пуст. Забег начинается на
первом поставленном блоке или при выходе со старта на паркуре, заканчивается
на золотой нажимной плите. Время считается по серверным тикам (50 мс за тик).
Рейтинг с этим таймером хранится в `fastbridge-lanix-ticks-v1-stats.yml`.
Старые результаты доступны через `/fb oldtop`, а записи сохраняют свой шаблон
островов и исходное время. После финиша экран показывает время, а на бесконечной
трассе — дальность и время. Личный рекорд и тренировочная попытка помечаются
отдельно. Режим практики и личная точка старта отключают зачёт в рейтинге.
Практику можно включить через настройки или `/fb practice`. Второй слот
пополняется выбранными практис-блоками. В Movement паркуре их можно крепить
к элементам своей трассы и своим постройкам. После падения остаются блоки из
второго слота, обычные блоки исчезают. Ручной сброс, смена карты, выход и
выключение практики очищают дорожку.

### 17.23. Стиль боя: косметика дуэлей и BedWars

`BattleStyle` добавляет `/style` и кнопку «Стиль боя: дуэли и BedWars» в свободный
слот 22 главного `/perks`. Выбор хранится по UUID в `battle-styles.yml` и сохраняется
атомарно сразу после изменения. По умолчанию все четыре категории выключены.

| Минимальный ранг | Победа / личный эффект убийства | Личная карточка победы | Личный звук |
| --- | --- | --- | --- |
| Без ранга | Выключено | Выключено | Выключено |
| VIP | Сердца | GG, хорошая игра! | Звон победы |
| MVP | Музыкальный круг | Чистая победа | Музыкальная нота |
| MVP+ | Звёздный след | Чемпион арены | Новый уровень |
| APEX | Северное сияние | На вершине APEX | Салют |
| LEGEND | Корона победителя | Легендарный финал | Голос дракона |

Старшие ранги получают доступ к вариантам младших. Доступ проверяется при выборе
и воспроизведении: после окончания ранга неподходящий сохранённый вариант
временно считается выключенным. Переключатель видимости доступен бесплатно всем:
он скрывает новые входящие частицы, личные карточки и звуки, но не меняет настройки
сторонних плагинов. Сброс отключает выбранные стили, сохраняя настройку видимости.

Эффект убийства — один короткий пакетный акцент вокруг самого убийцы, видимый
только ему. Положение противника не показывается. Нет реальных сущностей,
молний, взрывов, фейерверков, предметов, зелий, изменений здоровья, урона, скорости,
блоков, валюты или наград. Убийства по себе игнорируются, повторное событие одного
погибшего в течение 1000 мс отсекается.

После победы проигрываются восемь кадров частиц каждые четыре тика. Получатели —
только участники и зрители завершённого матча, в том же мире, не дальше 32 блоков
от места победы, с учётом скрытия игрока и персонального отключения эффектов.
Выход, удаление от точки больше чем на 32 блока, смена мира или недоступность ранга
прерывают анимацию. Карточка и звук адресованы только победителю; глобальный чат
не изменяется. Все шаблоны фиксированы, произвольного текста или команд нет.

`BattleStyleBw` слушает `GameEndEvent` и `PlayerKillEvent` BedWars1058 на MONITOR,
не меняет события, сообщение об убийстве, звук самого BedWars и состав команд.
`BattleStyleAlley` проверяет матчи раз в пять тиков: победа определяется только
по `DefaultMatch.getWinner()` в `ENDING_MATCH`, не в `ENDING_ROUND`. Победители
и зрители берутся из модели матча, не из списка всех игроков мира. Изменение
счётчика убийств обрабатывает виртуальные смерти Alley в 1v1; в командных матчах
дополнительно используется обычное событие смерти. При выбранном родном эффекте
убийства Alley новый акцент пропускается, настройки Alley не перезаписываются.
Повторные события завершения матча не создают повторных празднований.

`/style preview` показывает выбранное оформление только самому игроку,
не чаще раза в 15 секунд и вне активного матча Alley/BedWars. `/style toggle`
переключает отображение, `/style reset` сбрасывает выбранное.
Категории команд: `/style victory|kill|message|sound <id>`; GUI перечисляет варианты.

Жизненный цикл подключён к существующему запуску/остановке FastBridge внутри
ApexTierTests. Патч сохраняет остальные классы рабочего JAR, добавляя только модуль
BattleStyle и объявление команды `style` в plugin.yml. В тестовом стенде реальные
API-классы Alley и BedWars используются с фикстурами матчей, отдельно от живых арен.


### 17.24. FastBridge: острова Akina и первое лицо реплеев

`FbIslands` читает встроенный `fastbridge/akina-v1.blocks`: 234 блока старта
и 254 блока финиша из APEX_FB_Akinaaaaa. Острова развёрнуты на 180° и подняты
с поверхности Y=10 на Y=70; грунт строительного мира и playerdata исключены.
Начало пропасти остаётся X=5, финиш — X=5+gap, шаг дорожек 30 блоков.
Для 16/24/32/64 блоков финиш переносится целиком; для бесконечной трассы отсутствует.
При смене геометрии очищаются известные отпечатки шаблонов, а повтор попытки
удаляет только блоки попытки. Защита не даёт заменить декор строительным блоком.

Конечная попытка завершается только по `PlayerInteractEvent`, `Action.PHYSICAL`
на `GOLD_PLATE`, чья позиция совпадает с финишным шаблоном своей дорожки:
X=5+gap+2, Y=71, Z=lane*30-1/0/+1. Требуется начатый таймер и незавершённая
попытка. Вход на остров, ПКМ, чужая или посторонняя плита не засчитываются.
Последняя поза пишется в реплей в обработчике нажатия.

Записи v5 содержат `layout: akina-v1` и `finish_rule: gold-plate`.
Все старые записи также отображаются на Akina, без перестройки мира в старые
платформы; историческое время результата в файле не меняется. Координаты
остаются нормализованными относительно дорожки и Y=70.
`FbIslands.removeLegacyPlatforms()` читает заголовки MCA и объединяет позиции
с уже загруженными чанками. На основном потоке снимает QUARTZ_BLOCK и
EMERALD_BLOCK во всём мире FastBridge через Bukkit; другие миры не затрагивает.
Число удалённых блоков и просмотренных чанков выводится в журнал.

Текущий рейтинг — `fastbridge-akina-plates-v1-stats.yml`. Прежние
`fastbridge-akina-v1-stats.yml` (финиш по краю острова) и `fastbridge-stats.yml`
сохранены и доступны через `/fb oldtop [карта]`. Очистка защищает рекордные
реплеи всех трёх таблиц. История, пресеты, приватные ACL и лимиты не меняются.

`FbCamera` отправляет нативный `PacketPlayOutCamera` с entity ID клиентского Ghost.
Кнопка-компас и `/fb camera [first|free]` доступны всем смотрящим запись.
Зритель остаётся в ADVENTURE с хотбаром управления; камера использует yaw/pitch
модели, тело не перемещается от клавиш. При удалении от камеры больше 8 блоков
якорь телепортируется рядом для загрузки чанков. Пауза, скорость и повтор не
сбрасывают выбранный вид. Завершение записи, выход, смена мира и disable возвращают
камеру к зрителю до уничтожения сущности. Приватность записи проверяется до запуска.

Сборка заменяет только FastBridge, Replay, FbIslands, FbCamera и ресурс островов
поверх точного текущего JAR. Остальные классы и plugin.yml остаются побайтно.
Для отката требуется снимок мира fastbridge вместе с прежним JAR: старый генератор
не удаляет нижние слои новых островов. Новые записи и статистику не удаляют.

Проверка: `SERVER_TEST=1` в test-fastbridge.sh запускает отдельный WindSpigot,
проверяет все длины, спавн, legacy/v4/v5, финиш по плитам, очистку платформ, паузу/повтор/выход и два protocol-47 сокета;
на проводе подтверждаются CAMERA-пакеты чужой сущности и сброс на собственный ID.
Визуальный рендер обычного клиента 1.8.8 и современных клиентов через ViaVersion
требует отдельной игровой приёмки.


#### Выбор лобби

`Hub` открывает `LobbyMenu` по `/hub menu` из главного лобби, дуэлей и BedWars.
Хотбары Alley и BedWars вызывают эту команду по ПКМ на компасе. Нажатие карточки
текущего лобби просто закрывает меню. Остальные переходы выполняются следующим
тиком после клика по карточке.

#### Зимнее лобби GemRush

Изумруд в меню «Выбор лобби» переносит игрока в отдельный мир
`gemrush_lobby` на точку `106.5 / 61.5 / 72.5` лицом на юг. Карта лобби
копируется из ресурсов плагина при первом запуске. Звезда и NPC в нижнем
зале открывают форматы 2×2, 3×3 и 4×4. После выбора очереди игрок открывает
книгу класса и команды. Прокрутка хотбара доступна, пока игрок находится в лобби.
Голограммы показывают топ-3 по победам и убийствам с момента включения статистики.
Результаты завершённых матчей хранятся в `lobby-records.yml`.

Боевые арены находятся в `apex_rift`. Восемь отдельных слотов позволяют
запускать несколько матчей одновременно. Матч получает свободный слот,
как только набираются игроки с выбранными классами. На каждой стороне
четыре отдельные стартовые позиции. Если игрок покинул остров лобби,
он возвращается на входную плиту. Команда `/leave` завершает ожидание
и возвращает прежний инвентарь.

#### Арены BedWars

Шесть NPC открывают арены форматов 8×1, 8×2, 2×4, 4×3, 4×4 и 4×8.
В `bw_lobby` они стоят полукругом на пьедесталах из каменного кирпича и полублоков.
Плагин размещает подписи DecentHolograms по координатам NPC.
Администратор меняет скин командой `/bwmenunpc skin <формат> <ник Minecraft>`.
Команда `/bwmenunpc move <формат>` переносит NPC с подписью на место администратора
и сохраняет позицию и направление взгляда.
Числа обозначают количество команд и размер команды. Для 4×8 используется
отдельная копия Archway в группе T4 с минимумом восемь игроков.
При входе через хаб предметы выдаёт BedWars1058. Звезда «Арены BedWars»
в хотбаре и команда `/bwmenu` открывают один список.
Фильтр и сортировка работают одновременно. Активны матчи с отсчётом
или начавшейся игрой. Популярность считается по числу стартовавших матчей
с момента обновления и хранится в `arena-popularity.yml`. Арена клановых войн
скрыта из публичного списка.
Карточка идущего матча с разрешённым наблюдением показывает око Эндера.
Клик запускает штатный режим зрителя BedWars1058 только для нажавшего игрока.
Список проверяет состояние арены повторно при клике. Быстрая игра подбирает
арены с доступным входом игроком, а ожидающий `/rejoin` сохраняет место в матче.

В ожидании игроки с привилегией VIP и выше получают часы. После набора
минимума игроков ПКМ сокращает текущий отсчёт до пяти секунд.
При разрыве соединения `/rejoin` доступна всем игрокам и использует
штатную сессию BedWars1058 длительностью до 300 секунд.

### 17.25. Привилегии, раскладки и приватные матчи

Оферту можно опубликовать отдельно по адресу `/donate/documents/offer`.
Если на локальном диске Laravel есть `donation-offer.json`, сайт показывает этот текст
по ссылке в подвале и сохраняет его в заказе. Продажи и остальные документы
сохраняют свои ограничения. После публикации сбрасывается ключ кеша `site:footer`.

Настройка `public_catalog` открывает каталог и документы при заполненных реквизитах.
Она не подтверждает НПД, согласование документов или готовность оплаты. Пока `enabled`
выключен, обычные пользователи не могут создать заказ. Тестовые платежи доступны
администраторам и кураторам только после настройки документов и тестовых ключей.

Витрина `/donate` получает варианты срока из `DonationSettings::TERMS`.
Цены за 30 дней и за бессрочную привилегию задаются отдельно в копейках.
На 90, 180 и 360 дней по умолчанию действует скидка 10%, 20% и 30% соответственно.
В админке можно задать общие для всех статусов скидки от 0 до 90% без снижения с ростом срока.
Сервер применяет скидку к сумме за весь срок, округляет до ближайших 5 ₽ (минимум 5 ₽, половина шага вверх) и сверяет её с `expected_amount`.
Вариант «Навсегда» хранится в заказе как `days=0`. Его начальная цена равна 15 тарифам за 30 дней.
При выдаче срок действия равен `null`. Повторная покупка того же бессрочного статуса заблокирована.
В заказе сохраняются выбранный срок, цена и текст карточки на момент покупки.
В разделе доната администратор меняет описание каждого статуса отдельно.
Строки описания не управляют правами LuckPerms.


Отдельный `minecraft-donor-plugin` собирается в `ApexSocial.jar`; зависимости: ApexAuth, ApexTierTests, Alley и BedWars1058. Ранг определяется правами `apex.donor.vip`, `mvp`, `mvp_plus`, `apex`, `legend`, от старшего к младшему. Новые возможности не меняют состав экипировки, урон, ресурсы и обычные правила матчей.

| Ранг | Дополнительные раскладки дуэлей | Создание приватных BW и дуэлей |
|---|---|---|
| Игрок | 0 | нет; участие по приглашению бесплатно |
| VIP | 2 | нет |
| MVP | 3 | нет |
| MVP+ | 5 | нет |
| APEX | 8 | да |
| LEGEND | 12 | да |

`/privileges` открывает пять карточек рангов и переходы к раскладкам, приватным играм, боевым эффектам (`/style`) и сайту. В главном лобби свободный седьмой слот хотбара получает звезду с этой командой; занятый слот не перезаписывается. Мир берётся из `ApexTierTests/config.yml: hub.hub`. Предмет выдаётся только после авторизации, удаляется при выходе из главного лобби и защищён от переноса и выбрасывания. Лимиты пресетов, избранного, записей, дней и истории FB читаются из действующего `fastbridge-perks.yml`, см. 17.22.

`/layouts` открывает доступные редактируемые наборы Alley и профили раскладок. ЛКМ выбирает сохранённый профиль, ПКМ редактирует. Редактор — виртуальное меню: два нажатия меняют местами индексы слотов; вещи нельзя забрать. Хранится перестановка 36 индексов, проверенная на уникальность. При применении клонируются предметы текущего набора с исходным количеством и метаданными; броня не меняется. Основной бесплатный редактор Alley остаётся доступен. Перед первым платным выбором сохраняется основная перестановка. При окончании ранга основная раскладка возвращается в лобби, сохранённые профили остаются. В бою раскладки не применяются. Данные: `plugins/ApexSocial/layouts.yml`, запись через временный файл и замену.

`/private` открывает меню; `/private create bw карта` и `/private create duel набор` создают сессию хозяина APEX/LEGEND. `/private invite ник`, `/private accept хозяин`, `/private start`, `/private leave` управляют участниками. Приглашение живёт 60 секунд, ожидающая сессия — 10 минут. Один игрок состоит в одной сессии. Участники должны быть авторизованы и свободны от обычной пати и матча. Гостям привилегия не требуется. Дуэль рассчитана на двух игроков; BW сохраняет вместимость, команды и минимальное число игроков выбранной карты. Первая версия использует стандартные правила, без пользовательских модификаторов.

Для дуэли вызывается нативный MatchService с `teamMatch=false`, `affectStatistics=false`, `ranked=false`. Сайт также исключает такие матчи. Для BW резервируется пустая ожидающая арена, чужой вход, просмотр и телепорт внутрь блокируются. Обёртки только штатных StatsListener, LevelListeners и MoneyListeners пропускают постоянные счётчики и награды приватной арены, сохраняя остальные игровые события. Периодические начисления опыта и денег отменяются. При неподтверждённой защите наград приватный BW не открывается. Выход хозяина, участника во время игры, потеря ранга или перезапуск закрывают сессию. Игроки выходят нативным методом, мир освобождает штатная задача перезапуска; резерв снимается после готовности новой ожидающей арены.

Совместимость с WindSpigot: его WorldTickManager строит кэш миров до выполнения задач Bukkit. При нативной выгрузке зарегистрированного BW-мира адаптер убирает старый WorldTicker, чтобы ядро не тикало уже освобождённый ChunkProvider. Это устраняет воспроизводившееся падение при перезапуске арены. Сам JAR ядра не заменяется. Для обновления ApexSocial используется перезапуск сервера, не горячая перезагрузка плагина.

### 17.26. Раздел режимов, история и витрина на сайте

`/duels` — публичный раздел «Режимы» с вкладками дуэлей, BedWars, FastBridge, BuildFFA и GemRush. Ссылка есть в верхней и мобильной навигации и подвале. По умолчанию отображаются последние обычные дуэли всего сервера: фильтр набора и страницы по 20 записей. Режим выбирается карточкой с названием и описанием. Быстрые кнопки наборов в описании дуэлей синхронизированы с выпадающим фильтром истории; повторное нажатие выбранного набора снимает фильтр, любое изменение сбрасывает страницу на 1. Число матчей в заголовке берётся из meta.total текущего ответа, статус и онлайн — из server-status; вымышленных показателей нет. Личная история доступна после входа, `/duels/id` открывает историю игрока, ссылка есть в профиле. Страница использует общие content-page/content-card сайта. Адрес подключения берётся из server-status: apexpvp.pro; Публичный игровой домен apexpvp.pro задан владельцем; для проверки онлайна используется непосредственный адрес игрового сервера. Для index.html nginx отключает кэширование, хешированные ресурсы сохраняют обычный кэш.

`ModePublisher` в ApexSocial отправляет первый снимок через 5 секунд, затем раз в 60 секунд: нативные счётчики и арены BW, рекорды трёх версий FB и последние 20 публичных попыток каждого игрока. Чтение офлайн-БД BW и HTTP выполняются асинхронно; состояние активных игр и YAML снимается в основном потоке. Зарезервированные приватные арены и приватные попытки не публикуются. Игрок в FB или другом тренировочном мире не считается свободным для приглашения в приватную игру.

`POST /api/minecraft/modes/snapshot` защищён ключом Minecraft-сервера и лимитом 10 запросов/мин. `GET /api/minecraft/modes/{mode}` публичен для bedwars/fastbridge, лимит 60 запросов/мин. Снимки хранятся в minecraft_mode_snapshots; старый снимок не заменяет более новый. После 3 минут без обновления интерфейс показывает устаревшие данные. Рейтинги выдаются по 20 строк. BW: победы, финальные убийства, кровати и список арен с размером команд. FB: дистанции 16/24/32/64/inf, текущий финиш по золотым плитам, архив островов и классические платформы отдельно; время сортируется по возрастанию, бесконечная дистанция — по убыванию. Счётчики попыток и финишей относятся к последним 24 часам. Подробные попытки доступны только авторизованному владельцу; публичные строки не содержат UUID. Приватные записи остаются в игре.

Новые маршруты: `GET /api/minecraft/duels/recent` (общая история, лимит 60 запросов/мин), `GET /api/players/{user}/showcase` (опубликованная витрина), `PUT` и `DELETE /api/players/me/showcase` (владелец, авторизация, 30 запросов/мин). Поле `users.donor_showcase` — nullable JSON; миграция `2026_11_18_144811_add_donor_showcase_to_users_table` не меняет существующие данные профиля.

Витрина доступна при действующем донатном `server_rank_grants`; для уже выданных старых VIP-покупок Лавки проверяется завершённая очередь выдачи и срок 7/30/90 дней. Невыданная покупка доступ не открывает. Владелец выбирает режим, одну из тем classic/obsidian/aurora/ember, заголовок до 48 символов, свой матч и полученное достижение. Сервер проверяет принадлежность, удаляет HTML из заголовка и не принимает чужой user_id. По окончании ранга публичная витрина скрывается, настройки сохраняются; сброс владельцу доступен и без активного ранга. Бесплатный конструктор профиля не заменяется.

Итоги дуэлей доставляются через `website-duel-outbox` в каталоге ApexTierTests. JSON сохраняется до HTTP-запроса, после ошибки остаётся на диске, после перезапуска подбирается повторно. Не более двух запросов одновременно; опрос очереди раз в 5 секунд, повтор ошибки через 5–60 секунд. Повторный match_key идемпотентен на сайте. При ошибке записи на диск завершённый матч остаётся в памяти для повторной попытки. В API передаётся played_at завершения, а не время поздней доставки; допускается рассогласование часов до 5 минут. Приватные матчи и командные события в эту общую историю не включаются.


**Восстановленные счётчики и подробная история дуэлей.** Снимок modes/snapshot также принимает необязательный раздел duels с UUID, ником, wins/losses из постоянных профилей Alley. Это обычные матчи из очереди: статистика приглашений и приватных тренировок в эти счётчики не добавляется. GET players/{user}/duels возвращает их отдельно в server_stats; stats и meta.total остаются статистикой списка MinecraftDuel. Сопоставление накопленных счётчиков выполняется по minecraft_uuid, а не по совпадающему старому нику. Ранее Alley не сохранял previousMatches в MongoDB: нельзя восстановить соперника, точное время и длительность из суммарных побед. Интерфейс показывает это ограничение вместо ложного утверждения, что игрок не играл.

Обычные приглашения Alley тоже имеют affectStatistics=false. Поэтому доставка истории исключает только явно помеченные ApexSocial приватные объекты матчей и командные игры; флаг нативных наград сам по себе не скрывает приглашение. Метки приватности сохраняются до освобождения объекта даже после закрытия сессии. Если API меток несовместим, для таких матчей действует запрет публикации. Победитель фиксируется в ENDING_MATCH, а после исчезновения матча перечитывается из сохранённого объекта: быстрое нативное удаление между опросами не теряет итог. Промежуточный победитель раунда не публикуется как итог матча.

### 17.27. StickFight, Fireball Fight и The Bridge

`ops/minecraft/build-modes` — плагин `ApexBuildModes` для WindSpigot 1.8.8.
Зависит от `Alley` и `ApexBuildWorlds`. Использует существующие очереди практики,
меню вызова `/duel <ник>`, статистику и завершение матчей Alley.
Административная `/buildmodes` показывает готовность; право
`apex.buildmodes.admin` по умолчанию есть у операторов.

| Набор Alley | Шаблон | Условие победы |
|---|---|---|
| `StickFight` | `build_stickfight` | Первым разрушить 3 кровати соперника; после очка карта восстанавливается |
| `FireballFight` | `build_fireballfight` | Разрушить чужую кровать и окончательно убить соперника |
| `TheBridge` | `build_thebridge` | Первым забить 5 голов в чужой портал |

Комплекты:

- StickFight: палка «Отбрасывание I», 64 шерсти, ножницы; без брони и урона здоровью.
- FireballFight: железный меч, 128 шерсти, 5 огненных шаров, 2 TNT, ножницы,
  деревянная кирка и деревянный топор; все 3 инструмента с «Эффективностью I»;
  кожаные ботинки, поножи, нагрудник и шлем.
- TheBridge: железный меч, лук, алмазная кирка «Эффективность II», 128 глины,
  8 золотых яблок, 1 стрела; кожаные ботинки, поножи, нагрудник и шлем.

В этих наборах нет голода и урона от падения. В FireballFight смерть до потери
кровати запускает штатное возрождение Alley; после потери кровати смерть окончательная.
Смерть или падение в StickFight возвращает игрока на спавн без очка; своя кровать
защищена. При разрушении чужой кровати обе её половины восстанавливаются,
поставленные блоки убираются, игроки возвращаются на свои спавны. Разрушение
кровати не записывается как смерть. Победа наступает после 3 очков.
`ModeScoreboard` сохраняет оформление Alley, но заменяет 5 фиксированных
индикаторов старого StickFight на 3 ячейки кроватей только в этом режиме.

`ModeExplosions` оставляет Alley запуск огненных шаров и установку TNT, но
обрабатывает их взрывы только внутри `FireballMatch`. Шар сохраняет владельца во
время полёта; перед обработкой попадания владелец убирается, чтобы старый
обработчик Alley не применил второй взрыв. Метаданные TNT передаются новому
обработчику после установки. Повторные события одного взрыва игнорируются.
Вызов Bukkit-взрыва мощностью 2 не разрушает блоки автоматически; отдельная
обработка разрушает шерсть в радиусе 3 блоков, а для TNT — также доски и эндерняк.
Кровати и блоки за границами арены защищены.

`DefenceGlass` учитывает обычное и окрашенное стекло, обычные и окрашенные
стеклянные панели. Взрыв не разрушает их. Перед разрушением шерсти, досок или
эндерняка проверяется луч от центра взрыва до центра целевого блока: стекло на
пути останавливает разрушение. После удаления стекла TNT и огненный шар снова
могут разрушать открывшиеся блоки защиты. Стекло в пределах арены разрешено
разбивать обычным способом, включая пустую руку, только живому участнику
активного FireballFight в режиме выживания. Зрители и отсчёт перед началом
защищены; исходное состояние стекла записывается для восстановления карты.

Для игрока в том же активном матче базовый урон равен `maxDamage * (1-d/4)`,
но не меньше 0; `d` — расстояние от взрыва до точки на 0,9 блока выше ног.
`maxDamage`: огненный шар — 2 единицы здоровья, TNT — 8. Затем применяются
штатные модификаторы брони и другие проверки события урона Bukkit. Общий
обработчик Alley обнуляет взрывы; наш обработчик восстанавливает урон только
для помеченного источника собственного взрыва. Источник передаётся в NMS-вызов
взрыва, поэтому привязка сохраняется и при асинхронном расчёте WindSpigot.
При чужом взрыве урон не меняется.

Импульс действует в радиусе 5 блоков с `falloff=1-d/5`. Горизонтальная скорость
равна `1,4*falloff` для шара и `1,6*falloff` для TNT; вертикальная —
`1,15*sqrt(falloff)` и `1,25*sqrt(falloff)` соответственно. Собственный взрыв
тоже отбрасывает игрока; прямо под ногами он даёт подъём. Импульс отправляется
на следующем тике после пакета взрыва, а при асинхронном расчёте — повторно после
события урона, чтобы штатный импульс не перезаписывал вертикальную скорость.
Зрители и игроки другого матча не получают урон или этот импульс.
Владелец взрыва сохраняется для сообщения об убийстве соперника.

В Bridge смерть возвращает игрока на свой спавн без очка сопернику,
вход в свой портал также не даёт очко. Золотое яблоко полностью восстанавливает
здоровье; выпущенная стрела возвращается через 100 тиков (5 секунд).
Отложенные действия проверяют, что игрок всё ещё находится в том же матче.
Bridge и StickFight отправляют участникам и зрителям сообщения о смерти, падении
и убийце; повторные события одной смерти не дублируют сообщение.

Все три класса матчей используют `ModeLoadout` для выдачи свежих копий предметов
на старте и при возрождении. Старые сохранённые раскладки Alley не заменяют эти
фиксированные комплекты: наличие 2 TNT и инструментов не зависит от профиля игрока.

При запуске `BuildModes` проверяет безопасные спавны и порталы, создаёт схемы
`ApexStickFight`, `ApexFireballFight`, `ApexTheBridge` и регистрирует арены
`STANDALONE` только в памяти. Координаты и границы находятся в
`plugins/ApexBuildModes/config.yml`. Игровые экземпляры создаёт Alley в
`temporary_arena_world`: строительные оригиналы доступны через прежнюю
`/buildmap` и не служат полем боя. При следующем матче берётся свежая копия схемы.
После изменения постройки или координат нужен перезапуск, чтобы обновить схему.

`TemplateArena.createCopy` переносит порог пустоты вместе с вертикальным смещением
копии: исходный спавн Y=81 становится Y=100. `BridgeMatch` и `StickMatch` наследуют
`RespawningRoundsMatch`, который основан на `RoundsMatch`, но не даёт очко за
обычную смерть. Они задают 5 голов и 3 кровати соответственно. `FireballMatch`
сохраняет жизненный цикл `BedMatch`. Обёртки фабрик `Rounds`, `StickFight` и `Bed`
меняют только эти три набора; остальные режимы сохраняют фабрики Alley.
Обработчик порталов отменяет смену измерения и считает гол до старого обработчика
Alley, который не учитывает отмену события. Во время отсчёта гол не засчитывается.

Выход из раундовых режимов использует `getFromAllGamePlayers`: Alley помечает
игрока отключившимся до вызова обработки смерти, и обычный `getGamePlayer` уже
не находит его среди активных участников. Отключившийся участник помечается
проигравшим, поэтому матч штатно завершается с победой оставшейся стороны.
`MatchExitGuard` также подготавливает выход во время завершения раунда или
ожидания возрождения. Он обрабатывает `/leave`, `/l`, `/alley:leave` и реальный
выход с сервера для матчей Alley, сохраняя штатную обработку результата и очистку
арены. В FireballFight и раундовых классах подготовка вызывается также напрямую
из `handleDisconnect`, чтобы работал программный вызов команды.

Сборка: `bash ops/minecraft/build-modes/build.sh`; зависимости задаются
`ALLEY_JAR`, `SERVER_JAR`, `JAVA_HOME`. Интеграционный тест `test.sh` запускается
только на отдельном сервере с адресом `127.0.0.1`, портом 25595 и базой с префиксом
`ApexBuildModesValidation_`. Проверяет очереди, копии, 3 кровати StickFight,
восстановление карты, сохранённую раскладку без TNT, урон и вертикальный импульс
взрывов, возрождение и финальную смерть FireballFight, порталы и 5 голов Bridge.
Два клиента протокола 47 проверяют получение сообщений о смерти и убийце,
а прыгающий клиент — получение пакета вертикальной скорости.
Проверка стекла включает 4 его вида, разрушение пустой рукой и защиту шерсти,
досок и эндерняка от TNT, а также защиту от огненных шаров. Отдельный запуск
`TEST_SUITE=leave TEST_ROOT=... bash test.sh` проверяет выход из TheBridge,
StickFight, FireballFight, Boxing, Sumo и BedFight: оба игрока освобождены,
оставшийся участник побеждает, временная арена удалена.
Команд для выдачи игровых валют или новых наград плагин не добавляет.

### 17.28. Boxing и Soup

`ApexBuildModes` 1.3.0 исправляет счётчик Boxing: штатный обработчик Alley считает
попадания до проверки отмены события. Его два обработчика `NORMAL` пропускаются
только для атак по участникам Boxing; остальные режимы сохраняют штатную обработку.
На `HIGHEST` проверяются активный матч, противники и прямой удар игрока, урон обнуляется.
На `MONITOR` учитываются только неотменённые события. Для жертвы действует окно
10 тиков (0,5 секунды при 20 TPS); события в период неуязвимости и повторы в этом
окне не увеличивают личный и командный счёт. Победа — 100 попаданий в дуэли 1×1;
в командном матче порог умножается на размер меньшей команды.

Soup — новый штатный набор Alley с одной жизнью, доступный через очереди и `/duel`.
Включены `Ranked`, `NoHunger`, `NoFallDamage`, `DenyMovement`, `HealthBar`;
редактирование набора выключено. Используются включённые общие арены Waves и Autumn.
При запуске обновляются `kits.yml` и привязки `arenas.yml`, затем перезагружаются очереди.

| Предмет | Количество / зачарование |
|---|---|
| Алмазный меч | 1, Острота I |
| Железный комплект брони | Защита I на каждой части |
| Грибной суп | 35 отдельных порций |

ПКМ супом во время боя немедленно лечит до 7 HP (3,5 сердца) и заменяет суп миской.
При полном здоровье суп не расходуется. Лечение отправляет отменяемое событие
`EntityRegainHealthEvent(CUSTOM)`; естественная регенерация от сытости и мирного
режима блокируется. Набор Soup выдаёт «Скорость I» на весь бой. Клавиша выброса
не выбрасывает предметы, включая пустые миски. Смерть или `/leave` завершает дуэль.

`MatchRules` запрещает выброс предметов из рук и инвентаря в матчах Alley.
В BedFight можно сломать шерсть только в координатах, которые Alley учитывает
как установленные в текущем матче. Кровати обрабатываются правилами BedFight.
Команда `/specspeed` открывает выбор скорости 1–5 для наблюдателей в Alley
и BedWars1058. Скорость полёта восстанавливается после выхода из наблюдения.
Команды `/pl` и `/plugins`, включая варианты с префиксом пространства имён,
доступны операторам.

Страница `/client` показывает скриншоты клиента и ведёт на текущий установщик.
Мод Name Tags для Forge 1.8.9 показывает собственный ник в третьем лице.
Непрозрачные блоки перекрывают надпись через буфер глубины.
Резервная копия развёртывания включает оба изменяемых YAML-файла.

## Война за хребет (отключена)

Игра отключена по умолчанию (`FRONTIER_ENABLED=false`). Ссылки в меню, поиск,
маршрут SPA и подключение стартового диалога убраны; игровые исходники сохранены.
Middleware возвращает 404 для всех трёх API-маршрутов до проверки авторизации.
`GET /api/site` не содержит `frontier_launch`. Планировщик пропускает расчёт,
а прямой вызов `FrontierCampaign::run()` возвращает пустой массив без обращения
к базе и выдачи наград. Таблицы, состояние кампании, предметы и движок сохранены.
Для будущего запуска потребуется вернуть подключения интерфейса и включить флаг;
одного изменения даты недостаточно.

Ниже описана сохранённая реализация, недоступная игрокам в текущей версии.

Браузерная кампания находится по адресу `/frontier`. Laravel принимает авторизованные запросы `GET /api/frontier` и `POST /api/frontier`. Приказ привязан к пользователю, неделе и дню. Содержимое приватных операций и заметок фильтруется сервером.

Кампания состоит из двух недель, начиная с `FRONTIER_START_DATE`. В 21:00 МСК обработка планировщика закрывает приказы, а запрос после пропущенного расчёта может догнать расписание. Правила карты загружаются общим модулем JavaScript. Laravel хранит состояние в `frontier_campaigns`, удерживает блокировку строки в транзакции и запускает движок Node.js по `FRONTIER_NODE`. Браузер получает только доступную ему проекцию состояния.

Оплата спонсорства и запись состояния проходят в одной транзакции с журналом ApexCoin. При воскресном расчёте `frontier_awards` фиксирует уникальную пару игрока и недели. Награда поступает в штатный инвентарь. Предметы кампании выключены в каталоге и не участвуют в торговле, выдаче через бесплатный доступ к косметике или разведении.

В день старта `GET /api/site` сообщает окно показа вступительного баннера по Москве. `POST /api/frontier/launch-impression` атомарно регистрирует первый показ вошедшему игроку. Для гостей отметка хранится в браузере.


## Новогоднее восхождение

Ивент `/winter` — отдельные бесконечные платформенные забеги. Обновление страницы
не возобновляет старый забег: «Начать» и «Новый забег» бесплатно дают старт с нулевой
высоты и 5 жизнями. Рекорд в топе, собранные снежинки, подарки и постоянные улучшения
сохраняются на аккаунте. Пауза в открытой вкладке позволяет продолжить тот же забег.
Покупка жизни продолжает текущий забег, не вызывает start и не сбрасывает высоту.

### Физика, жизни и активности

Общие правила клиента и сервера — `frontend/src/game/winter/rules.mjs`, визуальная
часть — `canvas.js`, серверное воспроизведение — `Winter/engine.mjs`. Частота 60 шагов/с.
Координата высоты переводится в метры множителем 0,25. Игровой блок для падений —
32 пикселя: жизнь тратится при падении на 160 пикселей (5 блоков) от последней опоры.
Верхняя точка прыжка не считается опорой. Приземление ниже без такого провала безопасно.
Снежок также отнимает жизнь; ручной возврат к костру стоит одну жизнь и подписан в UI.
Каждый десятый уступ — лагерь. Он сохраняет возврат, но не лечит. После возрождения
120 шагов защиты от снежков. При нуле жизней движение и награды останавливаются;
можно начать заново бесплатно, потратить запасную жизнь или купить продолжение.

Маршрут одинаков для всех: уступы строятся между детерминированными опорами,
высота `index × 72 + 0…12`. Ширина обычных уступов уменьшается со 170 до 108 пикселей.

| Активность | Правило |
|---|---|
| Движущийся уступ | Индексы после 5-го с остатком 6 при делении на 13; колебание ±36 пикселей |
| Хрупкий уступ | Остаток 4 при делении на 11, без лагерей/движущихся; осыпается через 36 шагов, восстанавливается через 396 от касания |
| Трамплин | Остаток 9 при делении на 17 без предыдущих типов; импульс 850 вместо 710 пикселей/с |
| Обстрел | Каждый 7-й уступ кроме лагерей; предупреждение 60 шагов, пролёт 120, цикл 330–419 |
| Метель | Выше 1200 пикселей: 90 шагов предупреждения, ветер ±95 пикселей/с в последние 240 шагов цикла 1200 |
| Кристаллы | Уступы с остатком 2 при делении на 3 без лагерей; 3 снежинки каждый; три до следующего лагеря — ещё 25 |

### Подарки и временные бафы

Первый пролёт Санты — через 900 шагов (15 с), затем каждые 2700 (45 с активной игры).
За пролёт падает 3 личных подарка. Приземление — через 90 шагов после появления,
исчезновение — через 1800. Базовые награды 5 / 10 / 25 снежинок. Подарок может также
дать один из пяти бафов (`hash % 12 < 5`). Повтор обновляет срок до полной длительности,
а не суммирует её. На паузе игровое время и бафы не расходуются.

| Баф | Действие |
|---|---|
| ×2 снежинок | 300 с; удваивает снежинки из подарков, не из кристаллов |
| Двойной прыжок | 60 с; один дополнительный прыжок за каждый полёт |
| Щит | 120 с и 3 заряда; поглощает снежки |
| Магнит | 90 с; радиус сбора 110 пикселей |
| Ледоступы | 90 с; отменяют ветер и скольжение |

Уведомления о наградах и опасностях находятся в отдельном DOM-слое ниже HUD;
они не рисуются под непрозрачной верхней панелью. Активные бафы и оставшееся
время показаны в «Снаряжении».

### Постоянный магазин за снежинки

`winter.upgrades` хранит цены и описание уровней. Покупки доступны на паузе;
новый уровень действует со следующего забега. Временный баф не расходует постоянные
заряды двойного прыжка; подарочный щит расходуется раньше постоянного.

| Улучшение | Цены уровней, снежинки | Эффект уровней |
|---|---|---|
| Воздушный прыжок | 600 / 1500 / 3000 | 3 / 6 / 10 дополнительных прыжков за забег |
| Запасная жизнь | 1050 / 2700 | 1 / 2 применения за забег, клавиша E; не больше 5 текущих жизней |
| Походный щит | 600 / 1500 / 3000 | Блокирует 1 / 2 / 3 снежка за забег |
| Магнит собирателя | 450 / 1200 / 2700 | Радиус сбора 2 / 3 / 4 игровых блока |
| Альпийские ботинки | 600 / 1500 / 3000 | Ветер слабее на 30 / 60 / 100%; меньше скольжения |
| Счастливый мешок | 750 / 1800 / 3600 | +10 / 20 / 30% снежинок из подарков |

Бонус мешка перемножается с ×2, результат округляется вверх. Улучшения переживают
обновление страницы и новый забег. Снежинки тренировки в магазин не переносятся.

### API, платежи и проверка прохождения

| API | Действие |
|---|---|
| GET /api/winter | Топ-20, личная статистика, магазин и срок |
| POST /api/winter/start | Бесплатный новый забег с применением купленных уровней |
| POST /api/winter/sync | Последовательность нажатий; серверный пересчёт |
| POST /api/winter/life | Платное продолжение текущего забега |
| POST /api/winter/upgrades | Следующий постоянный уровень за снежинки |

Клиент отправляет до 120 шагов; сервер принимает не больше 240, маску ввода 0–31,
UUID сессии и номер фрагмента. Node.js пересчитывает физику, добычу и бафы. Проверяется
бюджет реального времени с допуском 2 с. Повтор фрагмента идемпотентен. После ответа
клиент восстанавливает подтверждённое состояние и воспроизводит ещё не принятые нажатия.
Клиент не передаёт желаемые высоту, жизни, уровни или награды.

Коллекции `fragile`, `buffs`, `upgrades` всегда кодируются объектами JSON, в том числе
пустыми. Старая разреженная запись уступов очищается от null при чтении: это устраняет
зависание первого кадра после загрузки. Исключение игрового цикла теперь показывает
остановку и возможность нового старта, вместо неподвижной сцены с кнопкой паузы.

Продолжение доступно при нуле жизней. Цены ApexCoin в текущем забеге: 10 000 → 20 000 →
50 000 → 100 000 → 200 000 → 500 000, далее ×2. Новый забег сбрасывает этот счётчик.
Оплата через `CoinService::credit` с отрицательной суммой, источником `purchase` и
ключом `winter-life:<user_id>:<purchase_id>`. Проверяются показанная цена, баланс
и срок; операция и жизнь записываются атомарно. UUID забега меняется, старые клиенты
не могут перезаписать купленную жизнь. Ответ содержит состояние продолжения.

Покупка улучшения блокирует пользователя и запись `winter_climbers`, проверяет
`expected_level`, максимальный уровень, срок и баланс снежинок. Списание, обновление
уровня и `winter_upgrade_orders` выполняются одной транзакцией. Повтор UUID покупки
не списывает валюту. Баланс снежинок обновляется и в состоянии физики, поэтому
последующий sync не возвращает потраченную валюту. ApexCoin магазин не затрагивает.

Топ сортируется по максимальной высоте, раннему времени достижения и ID. Заблокированные
аккаунты исключаются. 8 января 2027, 00:00 МСК, start/sync/покупки закрываются с 409,
топ остаётся доступен. Первому месту объявлен денежный приз 1000 ₽; выдача после итогов выполняется администратором вручную.

Ивент опубликован на `mc-apex.ru/winter`. В production включены `WINTER_ENABLED=true`,
`WINTER_ANNOUNCEMENT_ENABLED=true`, `WINTER_NODE=/usr/bin/node`; фронтенд собран с
`VITE_WINTER_ENABLED=true`, значение сохранено в его `.env`. По умолчанию в исходном
конфиге игра выключена. Миграции и данные ивента в production создаются отдельно;
локальные рекорды, аккаунты и тестовые покупки не копируются. Перед выкладкой
сохраняются исходники, оба `.env`, сборка фронтенда и полный дамп MySQL.
Проверки: `WinterClimbTest.php`, `WinterLaunchTest.php`, `rules.test.js`, тесты
однократного анонса, браузерная проверка движения, уведомлений и магазина.

### Приветственный анонс ивента

`WinterLaunchDialog` подключён глобально при включённом зимнем ивенте. Окно
фиксировано по центру viewport, с ограничением высоты и прокруткой на телефоне.
Текст приглашает в «Новогоднее восхождение», сообщает итоговую дату 8 января и приз
1000 ₽ первому месту. Дата берётся из `winter.ends_at`, сумма — из
`winter.announcement.first_prize_rubles`. На момент публикации идентификатор
кампании — `winter-2026-v1`, начало показа — 6 декабря 2026 по Москве.

`GET /api/site` включает `winter_announcement` только при активном ивенте и
включённом анонсе. Флаг `WINTER_ANNOUNCEMENT_ENABLED` позволяет отключить именно
анонс. `POST /api/winter/launch-impression` регистрирует первый показ аккаунту,
но продолжает возвращать show=true, пока нет явного закрытия. Старые записи показа
без `dismissed_at` не скрывают объявление.

Только «Закрыть», крестик закрытия и «На гору» отмечают анонс прочитанным.
Escape и фон не закрывают dialog. При обновлении страницы непрочитанное окно
появляется снова. `POST /api/winter/launch-dismiss` сохраняет `dismissed_at` для пары
аккаунт/кампания; повтор безопасен. Для гостей сохраняется отметка браузера/cookie
с ключом, заканчивающимся на `_closed_v2`; старые отметки о показе игнорируются.
При входе закрывшего окно гостя отметка переносится на аккаунт без второго показа.

Анонс ждёт окончания активного забега и закрытия других модальных окон. Он
проверяется при инициализации аккаунта, фокусе окна и изменениях видимости/DOM.
Сетевые ошибки показа не блокируют сайт. После явного закрытия локальная отметка
сохраняется сразу, подтверждение аккаунта повторяется при следующей загрузке.

### TAB: обычный список с кланом, привилегией и тиром

ApexTab 1.3.1 (`minecraft-tab-plugin`) сохраняет обычный список (layout выключен),
с оформленной шапкой APEX/режимы/онлайн/пинг и подвалом IP/сайт. Строка:
`[КЛАН] Привилегия Nickname Тир`. Тир больше не находится перед ником.
Цвет/жирность/small caps привилегии берутся из ServerRankService::RANKS;
скобки клана тёмно-серые, тег — banner_color сайта, приведённый к ближайшему
из 16 RGB-цветов Minecraft 1.8 (минимальная сумма квадратов отклонений).
В BedWars ник окрашивается в цвет команды сразу после её выбора в ожидании и после назначения в матче. Тег клана, привилегия и тир остаются в строке. Наблюдатели BedWars сортируются после участников, а внутри каждой группы сохраняется порядок по рангу и тиру.

При отсутствии цвета используется серый. TAB ставит владельца и персонал по весу ранга. Затем идут LEGEND, APEX, MVP+, MVP и VIP, после них игроки без привилегий. Внутри донатного ранга и среди игроков без привилегий порядок задаёт тир от S+ до E, затем ник.

GET `/api/minecraft/tiers` с прежним серверным ключом дополняется clan_color,
tab_prefix (только привилегия), tab_tier (цветной жирный тир). Активные ранги
выбираются одной общей выборкой server_rank_grants для всего пакета: старший
вес, без просроченных выдач. Старый prefix чата не меняется. Новых прав нет.

Плагин повторно использует Api.get ApexTierTests через reflection, без копирования
секретов. HTTP выполняется асинхронно раз в минуту и после входа, пакеты до 50
ников; запросы при массовых входах объединяются минимум на 5 секунд. Ошибка
сохраняет последний снимок. Три placeholders `%apextab_clan%`, `%apextab_rank%`,
`%apextab_tier%` читают immutable-снимок. Без данных поле пустое; чужие сведения
не подставляются. Тег очищается от форматирования/placeholders/MiniMessage/
управляющих символов и ограничен 10 кодовыми точками. TabLoadEvent регистрирует
поля после `/tab reload`. `/apextab refresh` запрашивает обновление.

Проверки: MinecraftTabTest — поля/права/цвета/просроченные ранги; test.sh —
очистка и палитра; src/test/run_server.py — изолированный WindSpigot с TAB 6.2.1,
LuckPerms, тестовым API и четырьмя клиентами protocol 47. Проверяются реальные
пакеты префикса, жирности, клана, суффикс тира, обновление и `/tab reload`.

### Жалобы с Minecraft-сервера

ApexReports 1.0.0 (`minecraft-reports-plugin`) добавляет `/report <ник>` с меню
причин и `/report <ник> <причина>` с текстом до 500 символов. Причины:
cheating, killaura, reach, autoclicker, fly, antikb, insult, other; русские
синонимы перечислены в README плагина. Неизвестная причина сохраняется как other
с исходным описанием. Жаловаться можно только после авторизации, на видимого
авторизованного игрока онлайн. Саможалобы запрещены; цель повторно проверяется
при выборе пункта меню. Инвентарь использует собственный InventoryHolder,
клики/drag блокируются, предметы не выдаются игроку.

POST `/api/minecraft/reports` защищён прежним middleware minecraft.server
и общим ключом, throttle 120 запросов/минуту на сервер. Поля: reporter/target
(ники 3–16 ASCII), reason из каталога, comment до 500 символов, world до 100,
x/z ±30 млн, y ±2048. Контроллер находит аккаунты по minecraft_username без
учёта регистра, запрещает заблокированного отправителя и жалобу на себя.
Транзакция с lockForUpdate на отправителе сериализует его жалобы.

Открытая жалоба user на того же игрока от этого аккаунта возвращается повторно
с created=false, HTTP 200. Новая — created=true, HTTP 201. Иначе действует
лимит одной жалобы в минуту по таблице reports, включая жалобы с сайта;
429 с Retry-After=60. Плагин дополнительно блокирует параллельный запрос,
выдерживает 5 секунд между попытками и 60 секунд после успешного ответа.
Перезаход не обходит серверный лимит. Ошибка HTTP сохраняет возможность повтора
и не подтверждает успех; повтор не создаёт дубликат открытой жалобы.

Запись создаётся через существующий ReportService как subject_type=user,
subject_id=target_user_id, reason=cheating для разновидностей читов, либо
insult/other. Comment включает конкретный вид и описание; snapshot [Minecraft]
содержит отправителя/цель, причину, мир, координаты цели и время UTC. Очередь,
счётчики и разбор — прежняя админка `/admin?tab=reports`; права не меняются.
Никаких автоматических наказаний и объявлений подозреваемому нет.

HTTP выполняется асинхронно через имеющийся Api.post ApexTierTests, с тем же
ключом (reflection привязывается один раз). Доступ отправителя проверяется
через AuthManager ApexAuth. После сохранения онлайн-персонал получает номер,
ники, причину, мир и ссылку на очередь. Допуск к уведомлениям:
apexreports.notify (default op) или активная inherited-группа LuckPerms
owner/curator/admin/moderator/moder/helper. Также обязательна авторизация.
Дубликат не рассылается повторно. Веб-права это не предоставляет.

Проверки: MinecraftReportTest — ключ, валидация, снимок, отсутствие наказания,
идемпотентность, лимит, права отправителя, очередь и решение модератора.
`tests/run-server.py` — отдельный WindSpigot 1.8.8 и четыре клиента protocol 47:
команда, меню, self/offline/auth, лимит, staff-only уведомления, повтор и отказ
API. Тестовые API/Auth и миры лежат только в target/. Миграций и новых
зависимостей сайта нет. Выкладка: сначала API, потом новый JAR со штатным stop
и резервной копией; общий /reload не используется.

### Подбор ресурсов в BedWars

Генераторы и улучшения кузницы выдают двойную порцию за цикл. На каждой базе Picnic одна точка железа и одна точка золота. Отображаемые названия карт задаются через `display-name` отдельно от ID арен. Голограммы кроватей отключены в настройках арен. Для клиентов Minecraft 1.7 обычный ПКМ по торговцу открывает штатное меню магазина или улучшений через адаптер ViaVersion.

Наблюдатели одной арены видят друг друга в мире и TAB. Краситель в пятом слоте переключает видимость для самого наблюдателя. Бойцам сторонние наблюдатели скрыты. Строки выбывших участников остаются в TAB бойцов, а их сущности не мешают установке блоков.

При подборе накопленных железа и золота их обычный объём получает подобравший
игрок. Каждый живой тиммейт в пределах трёх блоков от генератора получает такую
же порцию. Например, если двое подняли шесть и четыре слитка, оба получают по десять
при наличии места в инвентаре. Пометка генератора хранится на Bukkit-объекте,
который живёт вместе с выпавшим предметом. Слитки, выброшенные игроками, не копируются.

### Обновление позиций в пустых мирах

В WindSpigot 2.1.4 многопоточный трекер вызывает обычный EntityTracker, пока
список отслеживаемых сущностей пуст. Это сохраняет отправку уже поставленных
в очередь пакетов. Первый отслеживаемый объект возвращает многопоточный путь.
Исходник правки лежит в `ops/minecraft/windspigot-tracker-idle/`.

### Проверка угла атаки в WindSpigot

При атаке по игроку сервер проверяет текущий и предыдущий углы взгляда,
если углы отличаются. Если первый луч пересекает хитбокс вне допустимой
дистанции или упирается в блок, второй луч проходит собственную проверку.
Оба луча используют прежние ограничения дистанции и видимости для текущего
положения цели и положения из истории. Это покрывает порядок пакетов,
при котором поворот и атака обрабатываются на соседних тиках.

### Диагностика регистрации ударов

ApexPvpAudit 1.0.1 — пассивная ограниченная диагностика, исходники/инструкция
`ops/minecraft/pvp-audit/`. Доступ OP или apexpvpaudit.admin. Команды:
`/pvpaudit start Nick1 Nick2 [сек]` (10–300 секунд), `next` (следующая пара с
общим Alley Match, 180 секунд; ожидание не более 15 минут), `status`, `stop`.
Вне записи правила боя не меняются и боевые данные не собираются.

Для пары записываются ATTACK на стадии ProtocolLib MONITOR, изменения отмены/
урона конкретными Bukkit-обработчиками, итог захваченной цепочки, собственные
пакеты velocity, флаги Grim через родной EventBus API только во время записи, ping,
периоды/флаги неуязвимости, GameMode, мир/PvP, kit/state и интервалы тиков >75мс.
Это интервалы sync-задачи, не прямые значения MSPT. Флаг Grim не доказывает
отмену именно данного удара; отсутствие Bukkit event не равно пропуску честного
попадания: могли сработать штатная неуязвимость/фильтры ядра или пакетов.

Запись заканчивается по времени, выходу игрока, stop или выключению плагина.
Исходные RegisteredListener и их порядок восстанавливаются. Только выбранная
пара, до 20 000 строк и очередь 1024 с учётом пропусков. JSONL сохраняется в
plugins/ApexPvpAudit; без IP, чата или секретов. При активной записи не делать
reload других плагинов. Нативный изолированный тест проверяет реальные packets,
пропуск/отмену урона тестовым плагином, атрибуцию и восстановление обработчиков.

Аудит 08.12.2026: improved-hit-detection/instant-interaction уже включены;
hit-delay=20 и max-reach=3.5 сохраняются. Установленный Grim прямо предупреждает
о несовместимом ViaVersion fix-1_21-placement-rotation=true: переключено в false.
Reach-защита Grim сохраняется. Профиль knockback mmc содержит vertical-min=0.35
выше vertical-max=0, что в установленном ядре принудительно задаёт вертикаль
0.35 после ограничений; это зафиксировано для сравнения, профиль не меняется
без боевых измерений. Снимок последнего тика 6.26мс не является нагрузочным тестом.

Дополнительно по предупреждению Grim для TAB+ViaVersion включено
`compensate-for-packetevents-bug: true` в TAB: совместимость пакетов для клиентов
новее 1.8, с перезагрузкой только TAB. Оформление списка сохраняется. В версии
диагностики 1.0.1 используется typed FlagEvent.Channel Grim с ленивым verbose;
обработчик возвращает исходный cancelled и подписан только во время записи.
После установки подтверждены запуск и ожидание следующей дуэли. Боевые выводы
требуют отдельной записи: при установке онлайн один игрок, измерений дуэли нет.

**Результат реальной записи 08.12.2026.** MyDesole/lovekolol, Sumo+Boxing,
180 секунд: 1446 ATTACK, 430 damage events, 5 отмен BoxingCounter только в
конце Boxing, 351 velocity, 0 зафиксированных Grim flags, 3 интервала тика
>75мс (максимум 139.7мс), без потерь диагностической очереди. Нулевой урон
штатен для этих режимов. Разность пакетов и событий не является количеством
потерянных честных попаданий. Пинг MyDesole: медиана 29/пик 265мс, lovekolol:
11/21мс. Вертикаль 349 из 351 velocity равна 0.35 — профиль пока сохраняется.
Обычный режим с потерей здоровья этим тестом не проверен. Подробный разбор и
SHA исходного JSONL: ops/minecraft/pvp-audit/results/2026-12-08.md.

Выявлен и исправлен TabGuard после `/tab reload`: перед использованием
проверяется актуальный NameTagManager, при замене сбрасывается устаревший
paused-набор, неизменный менеджер сохраняет его. Ошибки ограничены одним
сообщением в минуту с типом исходной причины. Нативный run-tabguard.py
воспроизводит сбой установленного класса и проверяет повторную привязку
исправленного класса с настоящим TAB. Остальные механики плагина не меняются.


### Постоянная запись спорных ударов и зависаний

`ApexCombatDiagnostics` включён после запуска сервера. Он использует прозрачные
точки наблюдения в WindSpigot: пакет атаки, результат существующей проверки
ApexAttackReach, вызов attack, возвраты damageEntity и вызовы Bukkit listeners.
Результаты оригинальных методов сохраняются. Игровые значения reach,
knockback, урона и noDamageTicks и настройки античита не изменены.

В каждой подробной записи — время, ID/тик, поток выполнения, задержка от
наблюдения пакета, ping обоих игроков, наблюдаемые attack-пакеты за секунду,
серверные позиции и hitbox до/после, фактически использованный компенсированный
hitbox, здоровье/поглощение, motion и флаги неуязвимости. Также сохраняется
последняя декодированная позиция сущности из исходящих пакетов и её возраст.
Это не координата визуальной модели после интерполяции и рендера клиента.

Отказы стартовой неуязвимости, noDamageTicks, PvP/командного правила и
нижней damage pipeline размечены по фактической ветке возврата ядра.
Изменение cancelled/base/final damage связывается с конкретным Bukkit
listener и плагином. Отказ объединённой проверки дальности/видимости не
разделяется на выдуманные отдельные причины. Если атака не вызвала событие
урона и точная ветка не установлена, исход помечен как unresolved.

При `instant-interaction` пакет может выполняться вне потока тиков. Запись
содержит имя потока и возраст текущего тика; несколько полей мира не являются
атомарным снимком. Cancelled в ProtocolLib MONITOR означает состояние именно
в этой точке; фильтры PacketEvents/Grim могут работать в другом порядке.
Отсутствие сопоставленного core-callback за три секунды не объявляется
доказанным потерянным попаданием.

Настоящее время работы тика измеряется вокруг `MinecraftServer.A(BooleanSupplier)`.
Записываются тики >75 мс, p50/p95/p99/max за 1200 тиков. Watchdog раз в 10 мс
проверяет возраст тика и при >100 мс снимает до четырёх стеков серверного потока,
не чаще одного в 50 мс, до 48 кадров. Отдельно указано, находится ли поток
внутри тика: парковка вне тика не выдаётся за причину высокой CPU-нагрузки.

Общие счётчики учитывают все наблюдаемые core-входы. Подробные обычные
попадания и ожидаемые окна неуязвимости сохраняются выборкой 1/20;
другие исходы ограничены пятью строками в секунду на пару. Последние 200
подробных атак хранятся в памяти. Метка оператора сохраняет это окно,
а первый стек зависания может сохранить 20 последних атак, не чаще раза
в 30 секунд. Пропущенная в выборке строка не означает потерянный пакет.

Очередь — 4096 строк, при переполнении теряется телеметрия и растёт счётчик.
Диск записывается отдельным потоком: восемь файлов по 8 МиБ, всего до 64 МиБ,
не старше семи дней; при высокой активности старые файлы вытесняются раньше.
Путь — `plugins/ApexCombatDiagnostics/flight-*.jsonl`. В файлах нет IP, чата,
паролей, ключей сайта или полного содержимого пакетов. Ошибки callback
и записи отражаются в status и не меняют исход боя.

Команды требуют `apex.diagnostics.admin` (по умолчанию OP):
`/combatdiag status`, `last <ник>`, `mark <метка>`, `pause`, `resume`.
`/combatdiag profile` запрашивает spark-профиль только тиков >75 мс с интервалом
4 мс на 60 секунд, результат локально в `plugins/spark/*.sparkprofile`.
Работающая ручная запись spark сохраняется; штатный background sampler
уступает место краткой записи и возобновляется самим spark после неё.
Ручные spark-файлы не входят в лимит 64 МиБ регистратора.

Сборка, поля и анализатор — `ops/minecraft/combat-diagnostics/`.
Стенд сравнил исходное и наблюдаемое ядро в семи сценариях
(clear/spawn/window/cancel/zero/pvp/reach): здоровье совпало, pause также
сохранил исход боя. Проверены listener, стек искусственной паузы и локальный
spark-файл. Сетевой прогон: два протокольных клиента с RTT 9/110 и 110/9,
2/12 CPS, погоня/пауза цели/движение рядом со стеной/искусственные паузы тика.
В 16 сценариях — 448 атак, 116 damage events и 116 полученных клиентом velocity,
448 core-входов учтены без переполнения. Это не графический клиент и не
доказательство отсутствия конфликтов всех плагинов рабочего сервера.

### Единый стиль TAB и боковых панелей

Оформление Minecraft использует белый текст, светло-фиолетовые акценты,
серые подписи и тёмные разделители. Жирный заголовок имеет общий вид
`APEX ┃ РЕЖИМ`; footer ведёт на `mc-apex.ru`. Заголовки статичны.
Обычный TAB сохраняет формат `[КЛАН] Привилегия Ник Тир`, исходную жирность
привилегий и цвета клана с сайта. Цвета команд BedWars сохраняют смысл.

Источники оформления: `plugins/TAB/config.yml`,
`plugins/Alley/providers/scoreboard.yml`, sidebar-секции всех языков BedWars1058,
а также `Hub`, `FastBridge`, `FbHud` и общий `UiStyle` в ApexTierTests.
BedWars включает шаблоны для всех групп арен и состояний игрока/зрителя;
число строк ограничено 15 помимо заголовка, строки команд и игровые поля не
удаляются. В FastBridge отдельно оформлены забег и просмотр повтора.

Сборка, проверка и безопасная выкладка описаны в
`ops/minecraft/ui-style/README.md`. Установленный JAR патчится только классами
интерфейса, остальные классы, включая исправление TabGuard, сохраняются
побайтно. Выкладка проверяет исходные SHA-256, создаёт backup и выполняет
один штатный перезапуск с автоматическим возвратом файлов при неуспехе.


### Мастерская косметики APEX Client

Черновики удаляются через `DELETE /api/launcher/workshop/{project}` с проверкой
владельца и версии. Заявка в статусе `pending` при удалении становится `withdrawn`.
Перед отправкой проверяется название сохранённого черновика.

Администратор может снять одобренную работу с продажи в разделе «Мастерская
игроков» через `DELETE /api/admin/workshop/{submission}`. Работа переходит
в статус `archived`. Ранее выданная косметика, модели и история продаж остаются
доступны, новые покупки блокируются. Проверка статуса повторяется под блокировкой
в транзакции покупки.

### Мессенджер APEX Client

Вкладка «Сообщения» использует страницу `/messages` сайта в отдельном
`WebContentsView` с сессией аккаунта APEX. Представление загружается при
открытии вкладки, сохраняет открытый диалог при переключении вкладок и
закрывается при выходе из аккаунта. Режим APEXMessenger убирает оформление
сайта вокруг чата. Для голосовых сообщений клиент запрашивает доступ к
микрофону. Запрос разрешено обрабатывать только из активного окна чата APEX.

В игре мод показывает список бесед и подгружает историю по ID сообщения.
Строки вычисляются заново при получении изменённой истории. Опрос останавливается
на время чтения старых сообщений. Кнопка APEX Client передаёт ID текущего
диалога через локальный мост и открывает вкладку «Сообщения».

Девлог на странице `/client` и во вкладке клиента берётся из
`launcher/resources/client/devlog.js`. Готовящиеся изменения помечены отдельно
от версий, которые уже имеют номер.

### Модель рук и официальные плащи в ApexSkins

ApexSkins запрашивает `GET /api/minecraft/skin?profile=1&nick=…`. Для обычного
профиля сайт кэширует на 30 минут и возвращает оригинальное подписанное
свойство Mojang `textures` целиком. В нём остаются модель рук и надетый
официальный плащ. Проверка доступна по игровому нику, даже если он не привязан
на сайте. При временной недоступности Mojang плагин сохраняет предыдущий скин.

Для загруженного PNG модель берётся из настроек игрока. При подписи через
MineSkin проверяется, совпадают ли модель и запрошенный плащ с содержимым
подписанной текстуры. Сочетание загруженного PNG и официального плаща зависит
от доступности плаща для MineSkin. Если сервис не выдаёт подпись с плащом,
подписанный скин показывается отдельно. Если подпись для загруженного PNG ещё не получена,
плагин сохраняет предыдущую подписанную текстуру или использует профиль Mojang.
Он не отправляет подставные текстуры с пустой подписью.

#### Публичное скачивание клиента

На время приостановки публичного скачивания страницы продвижения скрываются через `VITE_APEX_CLIENT_PUBLIC`, API загрузки закрывается через `LAUNCHER_PUBLIC_DOWNLOADS`, а Nginx запрещает прямые ссылки на установщики.


### Защита команд дуэлей и NPC

Управление дуэлями: `/apexduels`, `/apexduels reload`, `/apexduels debug`,
`/apexduels core`, `/apexduels items`. Старые рекламные алиасы удалены;
пространство команд — `apexduels:`. Административные проверки сохранены.
Внутреннее имя зависимости, пакеты, база и permission nodes остаются прежними
для совместимости. Видимый prefix и имя JAR — `ApexDuels`.

`ops/minecraft/security-hardening/` отключает автообновление ядра в конфиге
и исполняемых методах загрузчика. В CommandNPC удалены вызовы `Player.setOp`,
а `asOp()` всегда возвращает `false`; старый OP-флаг NPC также очищается.
`spawn` работает с обычными правами игрока из лобби, сохраняет штатные ветки
FFA и просмотра, запрещает выход телепортом из остальных активных состояний.
Переход из `PLAYING` в ветку `SPECTATING` по ошибке больше невозможен.
Нативная проверка выполняется на отдельном сервере с отдельной базой и
тестовым клиентом, включая проверку OP внутри команды, вызванной NPC.


### Build FFA — острова, шерсть и ротация карт

Плагин `ApexBuildFFA` 1.0.0, модуль `minecraft-buildffa-plugin` в
репозитории серверных плагинов. Команда `/bffa join`, вход через Citizens +
CommandNPC из `world` и `bw_lobby`. Команда NPC выполняется от игрока, без OP.
Выход `/leave` (также `/l`, `/hub`, `/lobby`, `/spawn`) очищает кит и
на production вызывает `hub`. Настройка — `apex.buildffa.admin`, по умолчанию OP.

Участники BuildFFA, включая OP и администраторов, играют в выживании без
полёта с обычной скоростью ходьбы и полёта (0,2 и 0,1). Ограничения проверяются
при входе, возрождении, после телепорта и раз в секунду. При входе снимаются
эффекты зелий; смена режима игры отменяется, в том числе из консоли.
Команды режима игры, полёта, ваниша, бессмертия, скорости, эффектов,
телепортов и выдачи вещей блокируются по `blocked-commands`; префикс
плагина перед двоеточием не обходит список. При запрете предлагается `/leave`.
Игрок с метаданными `vanished=true` не входит в режим, а включивший ваниш
внутри режима покидает его при следующей секундной проверке. После `/leave`
эти ограничения не применяются. Администратор, пришедший наблюдать через
телепорт без входа в режим, участником не считается.


Карты `buildffa_a` (Reef), `buildffa_b` (Relic), `buildffa_c` (Skyline),
`buildffa_desert` (Desert) и `buildffa_winter` (Winter) загружаются самим плагином,
MultiWorld не требуется. Архив карт OriginBuilds не хранится в Git.
`/bffa admin addmap <мир> <название>` вычисляет границы, ищет метку бедрока на спавн-островке и создаёт
NPC магазина/заданий/хотбара и два топа. Без метки требуется `setspawn` на
безопасной площадке островка; временная кварцевая площадка после переноса
удаляется. Для Reef и Skyline используется метка бедрока; для Relic —
нижняя центральная площадка на Y=74 (спавн 86.5, 74, 69.5), для Desert
и Winter — открытая сторона центрального островка перед обелиском/деревом.
NPC стоят одной группой на общем уровне, видны со спавна и не скрыты
центральным объектом; топы вынесены отдельно. Фиксированные координаты —
`minecraft-buildffa-plugin/deploy/layouts.json` в репозитории плагинов. Конфигурации — `plugins/ApexBuildFFA/maps/a.yml`, `b.yml`, `c.yml`, `desert.yml`, `winter.yml`.
Положение меняют `setplatform`, `setnpc`, `settop`; карты проверяют `list`.
`/bffa admin setmap <a|b|c>` переключает карту, `next` выбирает следующую.
`rename` и `rescan` выполняются администратором в мире карты.

Базовый кит: кожаные шлем и нагрудник, алмазные поножи и ботинки — без
зачарований; каменный меч Sharpness I, 64 шерсти и ножницы.
Цвет косметики применяется только к кожаным частям. Один и тот же кит
выдаётся при входе, возрождении и смене карты; награды серии остаются отдельно.
Безопасная зона повторяет форму связанного островка под спавном до 5 блоков
ниже него. Заливка ограничена 30 блоками от спавна, к краю добавляется 1 блок
защиты; настройки `spawn.max-radius` и `spawn.margin`. Пока форма ещё не
вычислена, используется круг радиусом 8. Ручной радиус карты сохраняет круг;
`/bffa admin autospawn` или `setspawn` без чисел возвращает автоматическую форму.
Блоки внутри зоны защищены. Только что появившегося игрока нельзя бить,
после выхода из зоны ещё 3 секунды действует защита. Вернувшийся из боя на
островок остаётся в бою. Поставленная шерсть исчезает через 10 секунд,
последние 2 секунды показываются трещины.
Шерсть самой карты после разрушения возвращается через 15 секунд при свободном
месте; остальные блоки защищены. Очередь обрабатывает не более 150 блоков за тик.
Фаербол радиусом 3 ломает только шерсть и отбрасывает; падение не наносит урон.

Последний удар действует для убийства 10 секунд, в том числе при падении в
бездну. За убийство: полное здоровье, золотое яблоко, 64 шерсти и 5 монет.
Четвёртое и дальнейшие убийства одной жертвы за 5 минут не дают статистику,
монеты, прогресс, серию и награду за голову; предметы и здоровье восстанавливаются.
Бездной считается высота на 10 блоков ниже нижней точки карты.

Помощь в убийстве получает каждый участник режима, который бил жертву
в последние 10 секунд, если добил другой игрок. Повторные удары одного
помощника дают одну помощь за смерть. Добивший не получает ассист; антифарм
убийства исключает и помощь. После возрождения история атакующих очищается.
Ассисты сохраняются в статистике и видны в `/bffa stats` и карточке Discord;
в старых профилях начальное значение — 0.

Награды серии: 3 — жемчуг; 5 — 2 фаербола; 7 — лук и 8 стрел;
10 — меч Sharpness II; 15 — 3 золотых яблока; с 20 каждые 5 — 2 фаербола
и 25 монет. С серии 10 назначается награда за голову 50 монет, затем +10
за убийство; над игроком золотое кольцо. Лут появляется через 60–120 секунд.
Ротация — каждые 15 минут; голосование `/bffa vote` начинается за 60 секунд,
предупреждения — 60/30/10 секунд и 5…1. Голосование — отдельный блок чата:
до трёх случайных карт, столбики голосов, кликабельные названия и отметка
своего выбора. Сначала выбираются карты, не входящие в две последние
сыгранные; недавние возвращаются, если вариантов не хватает.
`admin next` учитывает голоса. После переключения отображаются название
карты и число голосов. Монеты за убийство и подбор показываются над хотбаром.
Размещение шерсти вместо декора карты (сухой куст, снег и другие не-AIR блоки)
запрещено. Префикс сообщений — «APEX ┃ BuildFFA »».

`/bffa shop` — цвета, сообщения, звуки и частицы убийства;
`/bffa quests` — 3 дневных и 2 недельных задания; `/bffa hotbar` — раскладка.
Сброс дня — 00:00 Europe/Moscow, недели — понедельник. Топы: день и всё время.
`/bffa stats [ник]` показывает статистику. Данные в MongoDB
`buildffa_players`; адрес и база берутся из внутренней зависимости ядра
дуэлей. Сохранение в фоне раз в 30 секунд и при выходе. При невозможности
MongoDB есть файловый fallback, но production должен показывать в логе MongoDB.
Снимки статистики на сайт отправляет отдельный ApexStatsSync; его контракт
описан в разделе 6.7.5 технической книги. Прежний встроенный отправщик
`website.enabled` остаётся выключенным.

Нативный стенд проверяет карты, MongoDB, вход/кит, безопасную зону, урон,
награды, антифарм, таймеры шерсти, ротацию, меню и выход. Доработка PR №6 дополнительно
проверена на пяти картах: поддержка островковых спавнов и NPC, защита спавна,
защита после выхода, запрет замены декора, 10 секунд до исчезновения
шерсти, 15 секунд до восстановления моста и выбор `admin next` по голосам.
Совместимость реальных действий клиента с GrimAC и визуальные эффекты
не подтверждаются синтетическими Bukkit-событиями: нужна отдельная
проверка живым графическим клиентом.


### Статистика BuildFFA и выбор дистанции FastBridge на сайте

`GET /api/minecraft/modes/buildffa` использует абсолютные счётчики
`minecraft_player_stats` режима `buildffa`, поступающие от ApexStatsSync.
Возвращаются убийства, смерти, ассисты, текущая и лучшая серии; неизвестные
показатели остаются `null`. Рейтинг сортируется по `metric=kills|assists|best_streak`
по убыванию, при равенстве — по нику. Страница содержит 20 игроков, `user`
выбирает личные счётчики; в публичном ответе нет UUID или email.
Время обновления — максимум `updated_at` по счётчикам режима, задержка более
трёх минут отмечается как устаревшие данные.

Для `GET /api/minecraft/modes/fastbridge` необязательный `distance` при отсутствии
выбирается среди трасс с публичными рекордами выбранной таблицы, начиная с 16x1.
Явно выбранная трасса сохраняется даже при пустом результате. Ответ содержит
`distance` и `distances: [{key, label, records}]`. Каталог текущей версии включает
трассы с подъёмом 16x1, 21x2, 38x3, 51x5, 64x6, 83x7, две диагонали с подъёмом,
шесть movement-паркуров и inf. Дополнительные сохранённые трассы включаются
по их идентификаторам. Архив показывает трассы, для которых в нём есть записи.

ModePublisher читает действительные ключи `players.UUID.maps` из FbStats,
а не прежний список 16/24/32/64/inf. Поле `map` сохраняет исходный ID трассы;
результаты 16 и 16x1 не объединяются. Значение `best` у конечных трасс — миллисекунды,
у inf — блоки. Публичная история также принимает актуальные ID трасс.
Пять таблиц разделены:
`current` — fastbridge-lanix-ticks-v1-stats.yml;
`previous` — fastbridge-new-world-v1-stats.yml;
`plates` — fastbridge-akina-plates-v1-stats.yml;
`islands` — fastbridge-akina-v1-stats.yml;
`classic` — fastbridge-stats.yml.
Исключённые из рейтинга результаты не учитываются в количестве рекордов.

`GET /api/minecraft/modes/gemrush` читает раздел gemrush минутного снимка.
ModePublisher берёт победы и убийства из `ApexRift.lobbyDisplays.stats`,
того же состояния, что сохраняется в `plugins/ApexRift/lobby-records.yml`
и используется игровыми топами. `metric=wins|kills` задаёт сортировку;
при равенстве — по нику. Поражения, смерти и количество матчей не выводятся:
действующее хранилище их не содержит. Сохраняются результаты завершённых матчей
с определённым победителем согласно RiftLobbyDisplays.record.
Онлайн — количество участников состояния fighters, а не число записей статистики.

Обновление издателя допускает замену только ModePublisher.class с сохранением
схемы полей и методов: ops/minecraft/modes-native-publication. Смена тела методов
не перезапускает сервер и не сбрасывает состояние матчей; JAR на диске обновляется
тем же классом для следующих запусков.
