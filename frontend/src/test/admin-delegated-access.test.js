import { beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, shallowMount } from '@vue/test-utils'
import { routerKey } from 'vue-router'
import AdminDossier from '@/components/admin/AdminDossier.vue'
import AdminUserActions from '@/components/admin/AdminUserActions.vue'

const state = vi.hoisted(() => ({ auth: { user: null }, dossier: vi.fn() }))
vi.mock('@/stores/core/auth.js', () => ({ useAuthStore: () => state.auth }))
vi.mock('@/services/core/admin.js', () => ({ adminApi: { dossier: state.dossier } }))

const player = { id: 2, username: 'Player', role: 'user', is_banned: false, email_verified: true, apex_coins: 0 }
const data = {
  user: player, rank: {}, forum: { topics: [], replies: [] }, referrals: { invited: [], invited_by: null },
  reports_against: [], moderation: [], tier_tests: [], transactions: [], rating: null,
}
const options = { props: { userId: 2 }, global: { provide: { [routerKey]: { push: vi.fn() } }, stubs: { teleport: true, RouterLink: true } } }

beforeEach(() => {
  state.auth.user = { id: 1, role: 'user', staff_access: { owner: false, permissions: ['dossier'] } }
  state.dossier.mockResolvedValue(data)
})

describe('delegated dossier actions', () => {
  it('lets a regular account read the dossier without displaying account or economy actions', async () => {
    const wrapper = shallowMount(AdminDossier, options)
    await flushPromises()
    expect(wrapper.text()).toContain('Player')
    expect(wrapper.text()).not.toContain('Сменить ник')
    expect(wrapper.text()).not.toContain('Временный пароль')
    expect(wrapper.text()).not.toContain('Подарить предмет')
    expect(wrapper.findComponent({ name: 'AdminDossierInventory' }).exists()).toBe(false)
    wrapper.unmount()
  })

  it('shows only the explicitly assigned account actions regardless of the account role', async () => {
    state.auth.user.staff_access.permissions.push('user-account')
    const wrapper = shallowMount(AdminDossier, options)
    await flushPromises()
    expect(wrapper.text()).toContain('Сменить ник')
    expect(wrapper.text()).toContain('Временный пароль')
    expect(wrapper.text()).not.toContain('Подарить предмет')
    expect(wrapper.text()).not.toContain('Ранги сервера')
    wrapper.unmount()
  })

  it('does not show user-list action menus when no write permission is granted', () => {
    const wrapper = shallowMount(AdminUserActions, { props: { user: player } })
    expect(wrapper.find('.actions').exists()).toBe(false)
    wrapper.unmount()
  })

  it('offers only role assignment when that is the only granted user action', async () => {
    state.auth.user.staff_access.permissions.push('user-roles')
    const wrapper = shallowMount(AdminUserActions, { props: { user: player } })
    await wrapper.find('.btn-menu').trigger('click')
    expect(wrapper.text()).toContain('Изменить роль')
    expect(wrapper.text()).not.toContain('Забанить')
    expect(wrapper.text()).not.toContain('Аспекты')
    wrapper.unmount()
  })
})
