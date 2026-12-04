import { onMounted, onUnmounted, watch } from 'vue'
import { useAuthStore } from '@/stores/core/auth.js'
import { api, getCsrfCookie } from '@/services/core/api.js'
import { siteApi } from '@/services/site/site.js'
import { dialogState } from '@/utils/dialog.js'

const RECEIPT = 'apex_frontier_launch_2026_12'

function readReceipt() {
  try {
    const stored = localStorage.getItem(RECEIPT)
    if (stored) return stored
  } catch {
    // Use the cookie when browser storage is disabled.
  }
  return document.cookie.match(new RegExp('(?:^|; )' + RECEIPT + '=([^;]*)'))?.[1] ?? null
}

function saveReceipt(value) {
  try {
    localStorage.setItem(RECEIPT, value)
    return true
  } catch {
    document.cookie = RECEIPT + '=' + value + '; Path=/; Max-Age=604800; SameSite=Lax; Secure'
    return readReceipt() === value
  }
}

async function claim() {
  try {
    return await api.post('/frontier/launch-impression')
  } catch (error) {
    if (error.status !== 419) throw error
    await getCsrfCookie()
    return api.post('/frontier/launch-impression')
  }
}

export function useFrontierLaunch(dialog) {
  const auth = useAuthStore()
  const checked = new Set()
  let startsAt
  let endsAt
  let wakeup
  let checking = false
  let mounted = false

  const canShow = () => (
    mounted && auth.initialized && document.visibilityState === 'visible'
    && !dialogState.current && !document.querySelector('dialog[open]')
    && dialog.value && Date.now() >= startsAt && Date.now() < endsAt
  )

  async function check() {
    if (!canShow() || checking) return

    const account = auth.user?.id ?? null
    if (account !== null && checked.has(account)) return
    checking = true

    try {
      if (account === null) {
        const showGuest = () => {
          if (!canShow() || auth.user || readReceipt()) return
          if (saveReceipt('guest')) dialog.value.showModal()
        }
        if (navigator.locks?.request) {
          await navigator.locks.request(RECEIPT, showGuest).catch(showGuest)
        } else {
          showGuest()
        }
        return
      }

      const sawAsGuest = readReceipt() === 'guest'
      const result = await claim()
      checked.add(account)
      if (!mounted || auth.user?.id !== account) return

      if (sawAsGuest || result.show) saveReceipt('account')
      if (result.show && !sawAsGuest && dialog.value && !dialog.value.open) {
        dialog.value.showModal()
      }
    } catch {
      // A transient failure can retry on focus or the next visibility change.
    } finally {
      checking = false
    }
  }

  watch(() => [auth.initialized, auth.user?.id, dialogState.current], check)

  onMounted(async () => {
    mounted = true
    window.addEventListener('focus', check)
    document.addEventListener('visibilitychange', check)
    document.addEventListener('close', check, true)

    try {
      const schedule = (await siteApi.info()).frontier_launch
      if (!schedule || !mounted) return
      startsAt = Date.parse(schedule.starts_at)
      endsAt = Date.parse(schedule.ends_at)
      if (Date.now() < startsAt) {
        wakeup = window.setTimeout(check, startsAt - Date.now())
      }
      check()
    } catch {
      // The launch dialog must never prevent access to the site.
    }
  })

  onUnmounted(() => {
    mounted = false
    window.clearTimeout(wakeup)
    window.removeEventListener('focus', check)
    document.removeEventListener('visibilitychange', check)
    document.removeEventListener('close', check, true)
  })
}
