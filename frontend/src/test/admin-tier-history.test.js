import { expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { useAuthStore } from '@/stores/core/auth.js'
import { testerCabinetApi } from '@/services/testers/cabinet.js'
import { canAccessStaff } from '@/utils/routeAccess.js'
import AdminTierTestHistory from '@/components/admin/AdminTierTestHistory.vue'

vi.mock('@/services/testers/cabinet.js', () => ({
    testerCabinetApi: { adminTests: vi.fn(), adminTestHistory: vi.fn() },
}))

it('shows who took the request and opens its read-only chat', async () => {
    testerCabinetApi.adminTests.mockResolvedValue({
        data: [{ id: 21, user: { username: 'Player' }, mode: 'pvp', status: 'pending' }],
        current_page: 1, last_page: 1,
    })
    testerCabinetApi.adminTestHistory.mockImplementation(async (_, tab) => ({
        data: tab === 'events'
            ? [{ id: 3, actor_name: 'Tester', action: 'claimed', created_at: '2026-12-03T15:00:00Z' }]
            : [{ id: 9, username: 'Player', body: '<b>Когда играем?</b>', created_at: '2026-12-03T15:01:00Z' }],
        current_page: 1, last_page: 1,
    }))
    const pinia = createPinia()
    useAuthStore(pinia).user = { staff_access: { owner: false, permissions: ['testers', 'tester-events', 'tester-chat'] } }
    const wrapper = mount(AdminTierTestHistory, { global: { plugins: [pinia] } })
    await flushPromises()
    await wrapper.get('li button').trigger('click')
    await flushPromises()
    expect(wrapper.text()).toContain('Tester')
    expect(wrapper.text()).toContain('Взял заявку')

    await wrapper.findAll('button').find((button) => button.text() === 'Чат').trigger('click')
    await flushPromises()
    expect(testerCabinetApi.adminTestHistory).toHaveBeenLastCalledWith(21, 'messages', 1)
    expect(wrapper.text()).toContain('<b>Когда играем?</b>')
    expect(wrapper.find('.history-message b').exists()).toBe(false)
    expect(wrapper.find('form').exists()).toBe(false)
})

it('allows delegated panel users and does not infer that access from a title', () => {
    const roles = ['admin', 'moderator']
    expect(canAccessStaff({ role: 'user', staff_access: { owner: false, permissions: ['testers'] } }, roles, true)).toBe(true)
    expect(canAccessStaff({ role: 'admin', staff_access: { owner: false, permissions: [] } }, roles, true)).toBe(false)
    expect(canAccessStaff({ role: 'user', staff_access: { owner: true, permissions: [] } }, ['tester', 'admin'])).toBe(true)
})

it('does not request the journal or show chat controls with list-only access', async () => {
    const pinia = createPinia()
    useAuthStore(pinia).user = { staff_access: { owner: false, permissions: ['testers'] } }
    testerCabinetApi.adminTestHistory.mockClear()
    const wrapper = mount(AdminTierTestHistory, { global: { plugins: [pinia] } })
    await flushPromises()
    await wrapper.get('li button').trigger('click')
    await flushPromises()
    expect(testerCabinetApi.adminTestHistory).not.toHaveBeenCalled()
    expect(wrapper.text()).not.toContain('Чат')
})
