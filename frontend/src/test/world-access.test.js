import { describe, it, expect, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createPinia, setActivePinia } from 'pinia'
import { useAuthStore } from '../stores/core/auth.js'
import WorldAccessView from '../views/pets/WorldAccessView.vue'

vi.mock('../views/pets/WorldView.vue', () => ({
  __esModule: true,
  default: { template: '<div data-test="world-game">Игра</div>' },
}))

describe('World access', () => {
  for (const role of ['user', 'tester', 'admin']) {
    it('opens the world for ' + role + ' and prompts for login on logout', async () => {
      const pinia = createPinia()
      setActivePinia(pinia)
      const auth = useAuthStore()
      auth.user = { role }
      const wrapper = mount(WorldAccessView, {
        global: { plugins: [pinia], stubs: { RouterLink: true }, mocks: { $route: { fullPath: '/world' } } },
      })

      await flushPromises()
      expect(wrapper.find('[data-test=world-game]').exists()).toBe(true)
      auth.user = null
      await flushPromises()
      expect(wrapper.find('[data-test=world-game]').exists()).toBe(false)
      expect(wrapper.get('router-link-stub').attributes('to')).toBeDefined()
      wrapper.unmount()
    })
  }
})
