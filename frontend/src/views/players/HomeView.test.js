import { mount, flushPromises } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { beforeEach, expect, it, vi } from 'vitest'
import HomeView from './HomeView.vue'
import { useAuthStore } from '@/stores/core/auth.js'
import { homeApi } from '@/services/players/home.js'
import { tierTestsApi } from '@/services/tiers/tierTests.js'
vi.mock('@/services/players/home.js', () => ({ homeApi: { index: vi.fn() } }))
vi.mock('@/services/tiers/tierTests.js', () => ({ tierTestsApi: { list: vi.fn() } }))
vi.mock('@/components/tiers/TierTestForm.vue', () => ({ __esModule: true, default: { props: ['activeTest'], template: '<div data-test="test-form">{{ activeTest?.id }}</div>' } }))
vi.mock('@/components/players/HomeDashboard.vue', () => ({ default: { template: '<div>Личная панель</div>' } }))
vi.mock('@/components/players/UserName.vue', () => ({ default: { props: ['user'], template: '<span>{{ user.username }}</span>' } }))
beforeEach(() => { vi.clearAllMocks(); homeApi.index.mockResolvedValue({ players: [{ id: 1, username: 'RealPlayer', rating_points: 47, tier: 'B' }], news: [], clans: [] }); tierTestsApi.list.mockResolvedValue({ my_tests: [] }) })
async function setup(user = null, path = '/') {
  const pinia = createPinia(); const auth = useAuthStore(pinia)
  auth.initialized = true; auth.user = user
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/', component: HomeView }, { path: '/login', name: 'login', component: { template: '<div />' } }, { path: '/:pathMatch(.*)*', component: { template: '<div />' } }] })
  await router.push(path); await router.isReady()
  const wrapper = mount(HomeView, { global: { plugins: [pinia, router], stubs: { RouterLink: false } } })
  await flushPromises()
  return { wrapper, router }
}
it('sends guests to login with the application return address', async () => {
  const { wrapper, router } = await setup()
  await wrapper.get('.home-primary').trigger('click'); await flushPromises()
  expect(router.currentRoute.value.name).toBe('login')
  expect(router.currentRoute.value.query.redirect).toBe('/?tierTest=1')
  expect(tierTestsApi.list).not.toHaveBeenCalled()
})
it('opens the existing pending application instead of allowing a duplicate', async () => {
  tierTestsApi.list.mockResolvedValue({ my_tests: [{ id: 9, status: 'completed' }, { id: 10, status: 'pending' }] })
  const { wrapper } = await setup({ id: 1 })
  await wrapper.get('.home-primary').trigger('click'); await flushPromises()
  expect(wrapper.get('[data-test="test-form"]').text()).toBe('10')
})
it('resumes the application after authentication and removes the return flag', async () => {
  const { wrapper, router } = await setup({ id: 1 }, '/?tierTest=1')
  expect(wrapper.find('[data-test="test-form"]').exists()).toBe(true)
  expect(router.currentRoute.value.query.tierTest).toBeUndefined()
  expect(tierTestsApi.list).toHaveBeenCalledTimes(1)
})
it('renders real rating points and lets a failed home request be retried', async () => {
  homeApi.index.mockRejectedValueOnce(new Error('offline'))
  const { wrapper } = await setup()
  expect(wrapper.get('[role="alert"]').text()).toContain('Не удалось')
  await wrapper.get('[role="alert"] button').trigger('click'); await flushPromises()
  expect(wrapper.get('.home-ranking').text()).toContain('RealPlayer')
  expect(wrapper.get('.home-ranking').text()).toContain('47')
})
