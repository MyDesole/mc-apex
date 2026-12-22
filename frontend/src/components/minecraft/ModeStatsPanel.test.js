import { beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises } from '@vue/test-utils'
import { reactive } from 'vue'
import ModeStatsPanel from './ModeStatsPanel.vue'
const api = vi.hoisted(() => ({ get: vi.fn() }))
let auth
vi.mock('@/services/core/api.js', () => ({ api }))
vi.mock('@/stores/core/auth.js', () => ({ useAuthStore: () => auth }))
vi.mock('vue-router', () => ({ RouterLink: { props: ['to'], template: '<a><slot /></a>' } }))
const snapshot = (name = 'Alice') => ({ configured: true, updated_at: '2026-11-18T19:00:00Z', stale: false, summary: { players: 2, records: 1, attempts24: 10, finishes24: 3, beds: 6, final_kills: 9, arenas: 1, online: 0 }, players: [{ place: 1, name, user_id: 4, best: 1234, attempts24: 10, finishes24: 3, wins: 3, final_kills: 9, beds: 6, games: 5 }], arenas: [{ id: 'amazon', name: 'Amazon', teams: 8, team_size: 2, players: 0, max_players: 16, state: 'waiting' }], tables: [{ key: 'current', label: 'Новая карта', records: 1 }, { key: 'classic', label: 'Архив', records: 3 }], history: [], meta: { current_page: 1, last_page: 1, total: 1 }, personal: null })
beforeEach(() => { vi.clearAllMocks(); auth = reactive({ user: null }); api.get.mockResolvedValue(snapshot()) })
describe('живые данные BW и FB', () => {
  it('показывает реальные рекорды и передаёт дистанцию с архивом', async () => {
    const w = mount(ModeStatsPanel, { props: { mode: 'fastbridge' } }); await flushPromises()
    expect(w.text()).toContain('1.234 с'); expect(w.text()).toContain('Alice'); expect(w.text()).toContain('Попыток за 24 ч')
    await w.findAll('select')[0].setValue('16'); await flushPromises(); expect(api.get).toHaveBeenLastCalledWith('/minecraft/modes/fastbridge', expect.objectContaining({ params: expect.objectContaining({ distance: '16', page: 1 }) }))
    await w.findAll('select')[1].setValue('classic'); await flushPromises(); expect(w.text()).toContain('Архив предыдущей версии'); w.unmount()
  })
  it('открывает дистанцию с рекордами и предлагает переход из пустой таблицы', async () => {
    api.get.mockResolvedValue({ ...snapshot(), distance: 'inf', distances: [{ key: '16', records: 0 }, { key: 'inf', records: 5 }] })
    const w = mount(ModeStatsPanel, { props: { mode: 'fastbridge' } }); await flushPromises()
    expect(w.findAll('select')[0].element.value).toBe('inf')
    expect(w.text()).toContain('Бесконечно · 5 рек.')
    expect(w.text()).toMatch(/1\s234 бл\./)
    api.get.mockResolvedValue({ ...snapshot(), distance: '16', players: [], distances: [{ key: '16', records: 0 }, { key: 'inf', records: 5 }] })
    await w.findAll('select')[0].setValue('16'); await flushPromises()
    expect(w.text()).toContain('Рекорды есть на других дистанциях')
    await w.get('.mode-empty-options button').trigger('click'); await flushPromises()
    expect(api.get).toHaveBeenLastCalledWith('/minecraft/modes/fastbridge', expect.objectContaining({ params: expect.objectContaining({ distance: 'inf' }) }))
    w.unmount()
  })
  it('BuildFFA показывает убийства и ассисты без таблицы арен BedWars', async () => {
    api.get.mockResolvedValue({ ...snapshot(), summary: { players: 2, kills: 12, deaths: 4, assists: 3 }, players: [{ place: 1, name: 'Fighter', kills: 12, deaths: 4, assists: 3, best_streak: 6 }] })
    const w = mount(ModeStatsPanel, { props: { mode: 'buildffa' } }); await flushPromises()
    expect(w.text()).toContain('Статистика BuildFFA'); expect(w.text()).toContain('Fighter')
    expect(w.text()).toContain('Ассисты'); expect(w.text()).toContain('Лучшая серия')
    expect(w.text()).not.toContain('Карты и текущие игры')
    await w.get('select').setValue('assists'); await flushPromises()
    expect(api.get).toHaveBeenLastCalledWith('/minecraft/modes/buildffa', expect.objectContaining({ params: expect.objectContaining({ metric: 'assists' }) }))
    w.unmount()
  })
  it('GemRush показывает только сохранённые победы и убийства', async () => {
    api.get.mockResolvedValue({ ...snapshot(), summary: { players: 2, wins: 3, kills: 12, online: 2 }, players: [{ place: 1, name: 'GemPlayer', wins: 3, kills: 12 }] })
    const w = mount(ModeStatsPanel, { props: { mode: 'gemrush' } }); await flushPromises()
    expect(w.text()).toContain('Статистика GemRush')
    expect(w.text()).toContain('GemPlayer')
    expect(w.text()).not.toContain('Кроватей')
    expect(w.text()).not.toContain('Ассисты')
    await w.get('select').setValue('kills'); await flushPromises()
    expect(api.get).toHaveBeenLastCalledWith('/minecraft/modes/gemrush', expect.objectContaining({ params: expect.objectContaining({ metric: 'kills' }) }))
    w.unmount()
  })
  it('BedWars показывает таблицу игроков и реальные арены', async () => {
    const w = mount(ModeStatsPanel, { props: { mode: 'bedwars' } }); await flushPromises()
    expect(w.text()).toContain('Amazon'); expect(w.text()).toContain('8 × 2'); expect(w.text()).toContain('Ожидание'); expect(w.text()).toContain('Кроватей разрушено'); w.unmount()
  })
  it('не раскрывает историю другого игрока даже при ошибочном ответе', async () => {
    auth.user = { id: 5 }; api.get.mockResolvedValue({ ...snapshot(), history: [{ at: 1, outcome: 'OTHER_HISTORY_SECRET', elapsed: 1000 }] })
    const w = mount(ModeStatsPanel, { props: { mode: 'fastbridge', userId: 4 } }); await flushPromises()
    expect(w.text()).toContain('Подробная история доступна самому игроку'); expect(w.text()).not.toContain('OTHER_HISTORY_SECRET'); w.unmount()
  })
  it('поздний ответ предыдущей дистанции не подменяет текущий топ', async () => {
    let resolve; api.get.mockReturnValueOnce(new Promise(r => { resolve = r }))
    const w = mount(ModeStatsPanel, { props: { mode: 'fastbridge' } }); await flushPromises(); api.get.mockResolvedValue(snapshot('NewRecord'))
    await w.findAll('select')[0].setValue('16'); await flushPromises(); resolve(snapshot('OldRecord')); await flushPromises()
    expect(w.text()).toContain('NewRecord'); expect(w.text()).not.toContain('OldRecord'); w.unmount()
  })
})
