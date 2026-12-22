import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { flushPromises, mount } from '@vue/test-utils'
import EchoCampaign from '@/game/echo/EchoCampaign.vue'
import { PIXEL_SPRITES, spriteSvg } from '@/data/shop/pixelSprites.js'

const api = vi.hoisted(() => ({ get: vi.fn(), post: vi.fn() }))
vi.mock('@/services/core/api.js', () => ({ api }))
let w, data
const initial = () => ({
  started: true, available: true, chapter: 1, completed: false, intro_seen: true,
  title: 'Незваный гость', subtitle: 'Первый след', art: 'village', seals: 5, ready: false,
  chapters: Array.from({ length: 6 }, (_, i) => ({ id: i + 1, title: i ? `Глава ${i + 1}` : 'Незваный гость', unlocked: !i, completed: false })),
  objectives: [{ key: 'collar', title: 'Ошейник', hint: 'Поговорить с Ликой', place: 'museum', ready: false, collected: false, text: null }],
  journal: [],
})
const button = (text) => w.findAll('button').find((b) => b.text().includes(text))
async function open() {
  w = mount(EchoCampaign, { props: { initialEdition: 'legacy' }, attachTo: document.body, global: { stubs: { Teleport: true } } })
  await flushPromises()
  await w.get('.echo-launch').trigger('click')
  await flushPromises()
}
beforeEach(() => {
  data = initial()
  api.get.mockReset().mockImplementation(async (url) => url.endsWith('/scene') ? { chapter: data.chapter, part: 'intro', title: data.title, art: 'village', lines: [{ speaker: 'Эхо', text: 'Я помню мельницу.' }, { speaker: 'Вы', text: 'Расскажи.' }] } : structuredClone(data))
  api.post.mockReset().mockImplementation(async () => structuredClone(data))
})
afterEach(() => { w?.unmount(); w = null; document.body.innerHTML = ''; document.body.style.overflow = ''; vi.useRealTimers() })

describe('Echo story campaign', () => {
  it('uses a real pixel sprite with a complete palette and matching row widths', () => {
    const sprite = PIXEL_SPRITES.echo
    expect(sprite.rows).toHaveLength(20)
    expect(sprite.rows[10].split('v')).toHaveLength(6)
    expect(PIXEL_SPRITES.echo_free.rows.join('')).not.toContain('v')
    expect(new Set(sprite.rows.map((row) => row.length))).toEqual(new Set([24]))
    for (const char of sprite.rows.join('')) if (char !== '.') expect(sprite.palette[char]).toBeTruthy()
    expect(spriteSvg('echo')).toContain('rect')
  })
  it('shows discovery through expeditions without auto-starting or unlocking chapters', async () => {
    data.started = false; data.available = false
    await open()
    expect(w.text()).toContain('К экспедициям')
    expect(api.post).not.toHaveBeenCalled()
    expect(w.findAll('.echo-chapters button:disabled')).toHaveLength(5)
    await button('К экспедициям').trigger('click')
    expect(w.emitted('navigate')).toEqual([['expeditions']])
  })
  it('opens real scene text and only acknowledges intro after finishing or skipping', async () => {
    data.intro_seen = false
    await open()
    await button('Продолжить историю').trigger('click'); await flushPromises()
    expect(w.get('.echo-dialogue__text').text()).toBe('Я помню мельницу.')
    expect(w.find('.echo-cinema .pixel-sprite').exists()).toBe(true)
    expect(api.post).not.toHaveBeenCalled()
    await button('Далее').trigger('click')
    expect(w.get('.echo-dialogue__text').text()).toBe('Расскажи.')
    await button('Начать поиски').trigger('click'); await flushPromises()
    expect(api.post).toHaveBeenCalledWith('/world/echo/act', { action: 'intro', chapter: 1 })
    expect(w.find('.echo-cinema').exists()).toBe(false)
  })
  it('keeps the current scene and displays an error when saving fails', async () => {
    data.intro_seen = false
    await open(); await button('Продолжить историю').trigger('click'); await flushPromises()
    api.post.mockRejectedValueOnce(new Error('Нет соединения'))
    await button('Пропустить сцену').trigger('click'); await flushPromises()
    expect(w.get('[role=alert]').text()).toBe('Нет соединения')
    expect(w.find('.echo-cinema').exists()).toBe(true)
    expect(button('Пропустить сцену').attributes('disabled')).toBeUndefined()
  })
  it('collects server-ready evidence and stores its text in the journal', async () => {
    data.objectives[0].ready = true
    await open()
    data.objectives[0].collected = true; data.objectives[0].text = 'Пять печатей'; data.journal = [{ chapter: 1, title: 'Ошейник', text: 'Пять печатей' }]
    await button('Исследовать находку').trigger('click'); await flushPromises()
    expect(api.post).toHaveBeenCalledWith('/world/echo/act', { action: 'collect', chapter: 1, key: 'collar' })
    expect(w.text()).toContain('Сохранено в журнале')
    await button('Находки').trigger('click')
    expect(w.get('.echo-entry').text()).toContain('Пять печатей')
  })
  it('requires a branch before the fifth chapter ending and passes that choice to its scene', async () => {
    data.chapter = 5; data.ready = true; data.chapters[4].unlocked = true
    data.objectives[0].collected = true
    await open()
    expect(button('Продолжить историю').attributes('disabled')).toBeDefined()
    await button('Доверить документы Лике').trigger('click')
    await button('Продолжить историю').trigger('click'); await flushPromises()
    expect(api.get).toHaveBeenCalledWith('/world/echo/scene', { params: { chapter: 5, part: 'outro', choice: 'lika' } })
  })
  it('restores scrolling and closes with Escape, leaving the campaign untouched', async () => {
    document.body.style.overflow = 'auto'
    await open()
    expect(document.body.style.overflow).toBe('hidden')
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }))
    await flushPromises()
    expect(w.find('[role=dialog]').exists()).toBe(false)
    expect(document.body.style.overflow).toBe('auto')
    expect(api.post).not.toHaveBeenCalled()
  })
  it('replays completed chapters without completing them again', async () => {
    data.completed = true; data.chapter = 6
    data.chapters.forEach((c) => { c.unlocked = true; c.completed = true })
    await open(); await button('Начало главы').trigger('click'); await flushPromises()
    await button('Вернуться в журнал').trigger('click'); await flushPromises()
    expect(api.post).not.toHaveBeenCalled()
  })
})
