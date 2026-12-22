import { beforeEach, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createMemoryHistory, createRouter } from 'vue-router'
import PlayerView from './PlayerView.vue'
import { useAuthStore } from '@/stores/core/auth.js'

const api = vi.hoisted(() => ({ get: vi.fn() }))
vi.mock('@/services/core/api.js', () => ({ api, getCsrfCookie: vi.fn() }))
vi.mock('@/components/feed/FeedList.vue', () => ({ default: { template: '<div />' } }))
const card = { props: ['user'], template: '<div><slot name="block" :block="{type:\'showcase\'}" /></div>' }
const showcase = { name: 'ShowcaseProbe', props: ['user', 'isMe'], template: '<div class="showcase-probe" />' }
const player = { id: 4, username: 'Owner', profile_blocks: [], clan_member: null }
beforeEach(() => { vi.clearAllMocks(); api.get.mockResolvedValue({ user: player, rank: {}, bridge: { techniques: [] } }) })
async function render(viewer, query = '?preview=1') {
  const pinia = createPinia(), auth = useAuthStore(pinia); auth.user = viewer; auth.initialized = true
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/players/:id', name: 'user', component: PlayerView }, { path: '/profile', name: 'profile', component: { template: '<div />' } }] })
  await router.push('/players/Owner'+query); await router.isReady()
  const wrapper = mount(PlayerView, { global: { plugins: [pinia, router], stubs: { PlayerCard: card, PlayerShowcase: showcase, PlayerSeasons: true, PlayerRatingBreakdown: true, BridgeTechniques: true } } })
  await flushPromises(); return { wrapper, router }
}
it('owner public preview renders the public showcase without skin uploads or showcase editing', async () => {
  const { wrapper, router } = await render({ id: 4, username: 'Owner' })
  expect(wrapper.getComponent(showcase).props('isMe')).toBe(false)
  expect(router.currentRoute.value.name).toBe('user')
  wrapper.unmount()
})
it('another signed-in visitor sees the same presentation mode', async () => {
  const { wrapper } = await render({ id: 8, username: 'Visitor' }, '')
  expect(wrapper.getComponent(showcase).props('isMe')).toBe(false)
  wrapper.unmount()
})
it('normal owner links still return to the editable profile', async () => {
  const { wrapper, router } = await render({ id: 4, username: 'Owner' }, '')
  await flushPromises(); expect(router.currentRoute.value.name).toBe('profile')
  wrapper.unmount()
})
