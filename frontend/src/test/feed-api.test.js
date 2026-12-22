import { afterEach, expect, it, vi } from 'vitest'
import { feedApi } from '@/services/feed/feed.js'
afterEach(() => vi.unstubAllGlobals())
it('sends edits and preference removal as authenticated JSON requests', async () => {
  const fetchMock = vi.fn().mockResolvedValue({ ok: true, json: async () => ({ ok: true }) })
  vi.stubGlobal('fetch', fetchMock)
  await feedApi.update(7, 'Исправлено')
  expect(fetchMock.mock.calls[0]).toEqual(['/api/feed/posts/7', expect.objectContaining({ method: 'PUT', credentials: 'include', body: JSON.stringify({ body: 'Исправлено' }) })])
  await feedApi.updateComment(9, 'Ответ')
  expect(fetchMock.mock.calls[1]).toEqual(['/api/feed/comments/9', expect.objectContaining({ method: 'PUT', body: JSON.stringify({ body: 'Ответ' }) })])
  await feedApi.preference('hide_user', 4, false)
  expect(fetchMock.mock.calls[2]).toEqual(['/api/feed/preferences', expect.objectContaining({ method: 'DELETE', body: JSON.stringify({ kind: 'hide_user', target_id: 4 }), headers: expect.objectContaining({ 'Content-Type': 'application/json' }) })])
})
