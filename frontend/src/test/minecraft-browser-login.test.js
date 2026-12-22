import { beforeEach, expect, it, vi } from 'vitest'
import { flushPromises, mount, RouterLinkStub } from '@vue/test-utils'
import { reactive } from 'vue'
import MinecraftLoginView from '@/views/auth/MinecraftLoginView.vue'
const mocks = vi.hoisted(() => ({ auth: null, route: null, post: vi.fn() }))
vi.mock('@/stores/core/auth.js', () => ({ useAuthStore: () => mocks.auth }))
vi.mock('vue-router', () => ({ useRoute: () => mocks.route }))
vi.mock('@/services/core/api.js', () => ({ api: { post: mocks.post } }))
const token = 'a'.repeat(64)
const setup = () => mount(MinecraftLoginView, { global: { stubs: { RouterLink: RouterLinkStub } } })
beforeEach(() => {
  sessionStorage.clear(); mocks.auth = reactive({ user: { id: 8 } }); mocks.route = { hash: '#'+token }
  mocks.post.mockReset().mockResolvedValue({ nickname: 'Player', ip: '203.0.113.8', code: '654321', approved: false })
})
it('only inspects the request on opening and requires explicit confirmation', async () => {
  const wrapper = setup(); await flushPromises()
  expect(mocks.post).toHaveBeenCalledExactlyOnceWith('/minecraft/browser-login', { token })
  expect(wrapper.text()).toContain('654321')
  expect(wrapper.get('button[type="submit"]').element.disabled).toBe(true)
  await wrapper.get('input').setValue(true)
  await wrapper.get('form').trigger('submit'); await flushPromises()
  expect(mocks.post).toHaveBeenLastCalledWith('/minecraft/browser-login/approve', { token, code: '654321' })
  expect(wrapper.text()).toContain('Вход подтверждён')
  expect(sessionStorage.getItem('apex.minecraft-login.pending')).toBeNull()
  wrapper.unmount()
})
it('keeps the request across website login without putting its token in the redirect URL', async () => {
  mocks.auth.user = null
  const wrapper = setup(); await flushPromises()
  expect(mocks.post).not.toHaveBeenCalled()
  expect(wrapper.getComponent(RouterLinkStub).props('to')).toEqual({ name: 'login', query: { redirect: '/minecraft-login' } })
  expect(sessionStorage.getItem('apex.minecraft-login.pending')).toBe(token)
  wrapper.unmount(); mocks.route.hash = ''; mocks.auth.user = { id: 8 }
  const loggedIn = setup(); await flushPromises()
  expect(mocks.post).toHaveBeenCalledWith('/minecraft/browser-login', { token })
  loggedIn.unmount()
})
it('shows expired or wrong-account errors without offering an approval button', async () => {
  mocks.post.mockRejectedValue({ message: 'Ссылка истекла' })
  const wrapper = setup(); await flushPromises()
  expect(wrapper.get('[role="alert"]').text()).toBe('Ссылка истекла')
  expect(wrapper.find('button[type="submit"]').exists()).toBe(false)
  wrapper.unmount()
})
