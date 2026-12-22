export const releases = [
  {
    id: '0.16.3',
    title: ['Исправили запуск клиента', 'Client startup fix'],
    items: [[
      'Главная страница снова открывается после входа. Недавние диалоги в боковой панели ведут в новый мессенджер.',
      'The home page opens after signing in. Recent conversations in the sidebar open in the new messenger.',
    ]],
  },
  {
    id: '0.16.2',
    title: ['Мессенджер, мастерская и HUD', 'Messenger, Workshop and HUD'],
    items: [
      [
        'В клиенте теперь полный мессенджер APEX: поиск, беседы, ответы, пересылка, правки, реакции, закрепы, файлы и голосовые сообщения.',
        'APEX Client now includes the full messenger with search, group chats, replies, forwarding, editing, reactions, pins, files and voice messages.',
      ],
      [
        'В игре можно читать более ранние сообщения и отвечать правым кликом. Кнопка APEX Client открывает этот же диалог в приложении.',
        'In-game chat now loads older messages and supports right-click replies. The APEX Client button opens the same conversation in the app.',
      ],
      [
        'В мастерской появились поиск и скрытие деталей, фокус на выделении, выбор оси, точное перемещение и быстрое дублирование. Черновики можно удалить. Для модерации нужно указать название.',
        'The Workshop adds part search and visibility, focus on selection, axis constraints, precision movement and quick duplication. You can delete drafts and must name your work before submitting it.',
      ],
      [
        'В редакторе HUD появились сетка с центральными осями и отдельный переключатель привязки.',
        'The HUD editor adds an alignment grid with centerlines and a separate snapping toggle.',
      ],
    ],
  },
  {
    id: '0.16.1',
    title: ['Name Tags и новые иконки', 'Name Tags and new icons'],
    items: [
      [
        'Name Tags показывает твой ник в третьем лице. Стены и другие непрозрачные блоки перекрывают надпись.',
        'Name Tags shows your username in third person. Walls and other opaque blocks hide the label.',
      ],
      [
        'Обновили значки записи клипов, скриншотов, хитбоксов, настроек руки и других модов.',
        'Updated the icons for clips, screenshots, hitboxes, hand settings and other mods.',
      ],
    ],
  },
  {
    id: '0.16.0',
    title: ['Мастерская, чат и настройка модов', 'Workshop, chat and mod settings'],
    items: [
      [
        'В мастерской можно собрать модель из деталей, сгруппировать их, наложить текстуру и создать анимацию по ключевым кадрам.',
        'Build and group parts in the Workshop, apply textures and animate models with keyframes.',
      ],
      [
        'В переписке появились ответы, пересылка сообщений и вставка изображений.',
        'Chat gained replies, forwarding and pasted images.',
      ],
      [
        'Обновили поиск и настройки модов. Настройки предмета и руки учитываются в одном виде от первого лица.',
        'Updated mod search and settings. Item and hand settings are applied together in first person.',
      ],
    ],
  },
  {
    id: 'initial',
    title: ['Первый запуск и связь с APEX', 'Initial releases and APEX integration'],
    items: [
      [
        'Установщик, автообновление, подготовка Minecraft 1.8.9 и Forge, импорт настроек и библиотека аккаунтов.',
        'Installer, automatic updates, Minecraft 1.8.9 and Forge setup, settings import and an account library.',
      ],
      [
        'Друзья и уведомления APEX, история дуэлей, клипы, скриншоты и отправка диагностики.',
        'APEX friends and notifications, duel history, clips, screenshots and diagnostics.',
      ],
      [
        'Редактор HUD, настройки игрового чата, визуальные PvP-моды и профили производительности.',
        'HUD editor, in-game chat settings, PvP visuals and performance presets.',
      ],
    ],
  },
]

export function clientDevlog(language = 'ru') {
  const english = language === 'en'
  const index = Number(english)
  return releases.map(release => ({
    id: release.id,
    upcoming: Boolean(release.upcoming),
    version: release.upcoming ? (english ? 'Upcoming' : 'Готовится')
      : release.id === 'initial' ? (english ? 'Earlier' : 'Ранее') : release.id,
    title: release.title[index],
    items: release.items.map(item => item[index]),
  }))
}
