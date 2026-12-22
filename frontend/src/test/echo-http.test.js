import { afterEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import EchoCampaign from '@/game/echo/EchoCampaign.vue'

afterEach(() => { vi.unstubAllGlobals(); document.body.innerHTML = '' })
describe('Echo scene HTTP integration', () => {
  it.each([1, 5, 6])('sends chapter %s and scene part through the actual API client', async (chapter) => {
    const requests = []
    const state = { started: true, available: true, chapter, completed: false, intro_seen: false, title: 'История', art: 'village', chapters: [{ id: chapter, title: 'История', unlocked: true, completed: false }], objectives: [], journal: [] }
    vi.stubGlobal('fetch', vi.fn(async (url) => {
      requests.push(String(url))
      const parsed = new URL(url, 'https://mc-apex.ru')
      if (parsed.pathname.endsWith('/scene')) {
        const valid = parsed.searchParams.get('chapter') === String(chapter) && parsed.searchParams.get('part') === 'intro'
        return { ok: valid, status: valid ? 200 : 422, json: async () => valid ? { chapter, part: 'intro', title: 'История', art: 'village', lines: [{ speaker: 'Эхо', text: 'Я здесь.' }] } : { message: 'Заполните поле chapter.' } }
      }
      return { ok: true, status: 200, json: async () => state }
    }))
    const wrapper = mount(EchoCampaign, { props: { initialEdition: 'legacy' }, attachTo: document.body, global: { stubs: { Teleport: true } } })
    try {
      await flushPromises()
      await wrapper.get('.echo-launch').trigger('click'); await flushPromises()
      await wrapper.findAll('button').find(b => b.text().includes('Продолжить историю')).trigger('click'); await flushPromises()
      expect(requests).toContain(`/api/world/echo/scene?chapter=${chapter}&part=intro`)
      expect(wrapper.get('.echo-dialogue__text').text()).toBe('Я здесь.')
      expect(wrapper.find('[role=alert]').exists()).toBe(false)
    } finally { wrapper.unmount() }
  })
})
