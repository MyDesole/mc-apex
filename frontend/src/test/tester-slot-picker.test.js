import { describe, expect, it } from 'vitest'
import { mount } from '@vue/test-utils'
import TesterSlotPicker from '@/components/tiers/TesterSlotPicker.vue'

const slot = (id, day, hour = 12) => ({ id, starts_at: `2026-12-${day}T${hour}:00:00Z`, ends_at: `2026-12-${day}T${hour + 4}:00:00Z` })
const testers = [
  { tester: { id: 1, username: 'xDelejnee' }, slots: [slot(1, '09'), slot(2, '09', 16), slot(3, '10')] },
  { tester: { id: 2, username: 'TesterTwo' }, slots: [slot(4, '11')] },
]

describe('tester appointment picker', () => {
  it('shows only intervals for the chosen day and tester, with Moscow times', async () => {
    const wrapper = mount(TesterSlotPicker, { props: { testers } })
    expect(wrapper.findAll('.tester-time__slot').map(button => button.text())).toEqual(['15:00–19:00', '19:00–23:00'])
    await wrapper.find('[aria-label="Выбрать день"]').setValue('2026-12-10')
    expect(wrapper.findAll('.tester-time__slot')).toHaveLength(1)
    await wrapper.find('.tester-time__slot').trigger('click')
    expect(wrapper.emitted('select')[0][0].id).toBe(3)
    await wrapper.find('[aria-label="Выбрать тестера"]').setValue(2)
    expect(wrapper.find('[aria-label="Выбрать день"]').element.value).toBe('2026-12-11')
    await wrapper.find('.tester-time__slot').trigger('click')
    expect(wrapper.emitted('select')[1][0].id).toBe(4)
    wrapper.unmount()
  })

  it('keeps the booked choice visible while browsing another day and lets it be cleared', async () => {
    const wrapper = mount(TesterSlotPicker, { props: { testers, selectedId: 1 } })
    expect(wrapper.find('.tester-time__slot').attributes('aria-pressed')).toBe('true')
    await wrapper.find('[aria-label="Выбрать день"]').setValue('2026-12-10')
    expect(wrapper.find('.tester-time__selected').text()).toContain('xDelejnee')
    expect(wrapper.find('.tester-time__selected').text()).toContain('15:00–19:00 МСК')
    await wrapper.find('.tester-time__selected button').trigger('click')
    expect(wrapper.emitted('select')).toEqual([[null]])
    wrapper.unmount()
  })
})
