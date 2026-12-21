import { ref } from 'vue'
import { api } from '@/services/core/api.js'

export const launcherDownloads = ref(null)
let pending
let loadedAt = 0
export async function loadLauncherDownloads(force = false) {
  if (!force && launcherDownloads.value && Date.now() - loadedAt < 15000) return launcherDownloads.value
  if (pending) return pending
  pending = api.get('/launcher/downloads').then(data => {
    launcherDownloads.value = data
    loadedAt = Date.now()
    return data
  }).finally(() => { pending = null })
  return pending
}
