import { flushPromises, mount } from '@vue/test-utils'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import DotInboxView from './DotInboxView.vue'
import { api } from '@/services/core/api.js'

vi.mock('@/services/core/api.js', () => ({
  api: { get: vi.fn(), post: vi.fn() },
}))

describe('private dot inbox', () => {
  beforeEach(() => vi.resetAllMocks())

  it('lets the owner send text and displays replies as text, never HTML', async () => {
    api.get.mockResolvedValueOnce({ messages: [] }).mockResolvedValueOnce({
      messages: [{ id: 9, sender: 'dot', body: '<b>Ответ</b>' }],
    })
    api.post.mockResolvedValue({ id: 8 })
    const wrapper = mount(DotInboxView)
    await flushPromises()
    await wrapper.get('textarea').setValue(' Привет ')
    await wrapper.get('form').trigger('submit')
    await flushPromises()
    expect(api.post).toHaveBeenCalledWith('/dot-inbox', { body: 'Привет' })
    expect(wrapper.get('li').text()).toContain('<b>Ответ</b>')
    expect(wrapper.find('li b').exists()).toBe(false)
    expect(wrapper.get('textarea').element.value).toBe('')
    wrapper.unmount()
  })

  it('does not present a composer when the account cannot access the channel', async () => {
    api.get.mockRejectedValue({ status: 404 })
    const wrapper = mount(DotInboxView)
    await flushPromises()
    expect(wrapper.get('[role=alert]').text()).toContain('только владельцу')
    expect(wrapper.find('form').exists()).toBe(false)
    wrapper.unmount()
  })
})
