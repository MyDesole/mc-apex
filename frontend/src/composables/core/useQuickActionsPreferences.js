import { computed, onMounted, onUnmounted, ref, watch } from 'vue'

export const QUICK_ACTIONS = [
  { key: 'event', label: 'Ивенты', icon: 'sparkles' },
  { key: 'guides', label: 'Гайды', icon: 'book', path: '/guides' },
  { key: 'miner', label: 'Шахта', icon: 'pickaxe', path: '/miner' },
  { key: 'tester-chat', label: 'Чат с тестером', icon: 'chat' },
  { key: 'compose', label: 'Написать пост', icon: 'chat' },
  { key: 'messages', label: 'Мессенджер', icon: 'chat', path: '/messages' },
  { key: 'tier-test', label: 'Запись на тир-тест', icon: 'trophy' },
  { key: 'feed', label: 'Лента', icon: 'doc', path: '/feed' },
  { key: 'world', label: 'Мир APEX', icon: 'globe', path: '/world' },
  { key: 'friends', label: 'Друзья', icon: 'handshake', path: '/friends' },
  { key: 'clan', label: 'Мой клан', icon: 'shield', path: '/my-clan' },
  { key: 'inventory', label: 'Инвентарь', icon: 'gift', path: '/inventory' },
  { key: 'wallet', label: 'Кошелёк', icon: 'coin', path: '/wallet' },
  { key: 'shop', label: 'Магазин', icon: 'coin', path: '/shop' },
  { key: 'profile', label: 'Мой профиль', icon: 'frame', path: '/profile' },
  { key: 'forum', label: 'Форум', icon: 'doc', path: '/forum' },
  { key: 'support', label: 'Поддержка', icon: 'chat', path: '/support' },
]
export const preferencesKey = (id) => `apex.quick-actions.preferences.v1:${id}`
export const defaultPreferences = () => ({ hidden: false, buttons: QUICK_ACTIONS.slice(0, 7).map(action => action.key) })
export const quickActionsSettingsOpen = ref(false)
export function openQuickActionsSettings() { quickActionsSettingsOpen.value = true }
export function closeQuickActionsSettings() { quickActionsSettingsOpen.value = false }

export function readQuickActionsPreferences(value) {
  try {
    const parsed = JSON.parse(value)
    if (!parsed || typeof parsed !== 'object') return defaultPreferences()
    return {
      hidden: parsed.hidden === true,
      buttons: Array.isArray(parsed.buttons)
        ? [...new Set(parsed.buttons.filter(key => QUICK_ACTIONS.some(action => action.key === key)))]
        : defaultPreferences().buttons,
    }
  } catch { return defaultPreferences() }
}

export function useQuickActionsPreferences(accountId) {
  const preferences = ref(defaultPreferences())
  const key = computed(() => accountId.value == null ? null : preferencesKey(accountId.value))
  function load() {
    try { preferences.value = key.value ? readQuickActionsPreferences(localStorage.getItem(key.value)) : defaultPreferences() }
    catch { preferences.value = defaultPreferences() }
  }
  function save() {
    if (!key.value) return
    try { localStorage.setItem(key.value, JSON.stringify(preferences.value)) } catch { /* Still applies for this page. */ }
  }
  function setHidden(hidden) { preferences.value = { ...preferences.value, hidden }; save() }
  function setButton(button, enabled) {
    if (!QUICK_ACTIONS.some(action => action.key === button)) return
    const buttons = new Set(preferences.value.buttons)
    if (enabled) buttons.add(button)
    else buttons.delete(button)
    preferences.value = { ...preferences.value, buttons: [...buttons] }; save()
  }
  function reset() { preferences.value = defaultPreferences(); save() }
  function storage(event) { if (event.storageArea === localStorage && (event.key === key.value || event.key === null)) load() }
  watch(key, () => { closeQuickActionsSettings(); load() }, { immediate: true, flush: 'sync' })
  onMounted(() => window.addEventListener('storage', storage))
  onUnmounted(() => { window.removeEventListener('storage', storage); closeQuickActionsSettings() })
  return { preferences, setHidden, setButton, reset }
}
