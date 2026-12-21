import { flushPromises, mount } from '@vue/test-utils'
import { expect, it, vi } from 'vitest'

import ServerAddresses from './ServerAddresses.vue'

it('copies each address and shows feedback only for the clicked button', async () => {
  const writeText = vi.fn().mockResolvedValue(undefined)
  const original = Object.getOwnPropertyDescriptor(navigator, 'clipboard')
  Object.defineProperty(navigator, 'clipboard', { configurable: true, value: { writeText } })
  const wrapper = mount(ServerAddresses, { props: { address: 'apexpvp.pro' } })

  try {
    expect(wrapper.text()).toContain('Запасной вход через Европу')
    const [main, backup] = wrapper.findAll('button')
    await backup.trigger('click')
    await flushPromises()
    expect(writeText).toHaveBeenLastCalledWith('eu.apexpvp.pro')
    expect(backup.text()).toContain('Скопировано')
    expect(main.text()).toContain('Копировать')

    await main.trigger('click')
    await flushPromises()
    expect(writeText).toHaveBeenLastCalledWith('apexpvp.pro')
  } finally {
    wrapper.unmount()
    if (original) Object.defineProperty(navigator, 'clipboard', original)
    else delete navigator.clipboard
  }
})
