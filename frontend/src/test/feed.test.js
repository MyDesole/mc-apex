import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { mount, flushPromises, RouterLinkStub } from '@vue/test-utils'
import { reactive } from 'vue'
import { routerKey } from 'vue-router'
import FeedComposerDialog from '@/components/feed/FeedComposerDialog.vue'
import FeedPostCard from '@/components/feed/FeedPostCard.vue'
import FeedList from '@/components/feed/FeedList.vue'
import FeedVirtualList from '@/components/feed/FeedVirtualList.vue'
import { feedComposer, openFeedComposer } from '@/composables/feed/useFeedComposer.js'

vi.mock('@/echo.js', () => ({ onEchoReset: vi.fn(() => () => {}) }))
const mocks = vi.hoisted(() => ({ auth: null, publishers: vi.fn(), create: vi.fn(), like: vi.fn(), comments: vi.fn(), comment: vi.fn(), list: vi.fn(), remove: vi.fn(), removeComment: vi.fn(), likes: vi.fn(), view: vi.fn(), sync: vi.fn(), show: vi.fn(), update: vi.fn(), updateComment: vi.fn(), preferences: vi.fn(), preference: vi.fn() }))
vi.mock('@/stores/core/auth.js', () => ({ useAuthStore: () => mocks.auth }))
vi.mock('@/services/feed/feed.js', () => ({ feedApi: mocks }))
vi.mock('@/utils/dialog.js', () => ({ confirm: vi.fn().mockResolvedValue(true) }))
let wrapper
const post = { id: 5, body: '<script>опасный текст</script>', author: { id: 1, username: 'Player' }, created_at: '2026-12-07T10:00:00Z', attachment: null, likes_count: 0, comments_count: 0, reposts_count: 0, liked: false, can_delete: false }
const options = { attachTo: document.body, global: { provide: { [routerKey]: { push: vi.fn() } }, stubs: { teleport: true, RouterLink: RouterLinkStub, ShareToChatButton: true } } }
beforeEach(() => {
  window.Echo = undefined
  mocks.auth = reactive({ user: { id: 1, username: 'Player' }, isAuthenticated: true })
  for (const key of ['publishers','create','like','comments','comment','list','remove','removeComment','likes','view','sync','show','update','updateComment','preferences','preference']) mocks[key].mockReset()
  mocks.publishers.mockResolvedValue({ clans: [{ id: 9, name: 'Clan', tag: 'CL' }] })
  mocks.create.mockResolvedValue({ post: { ...post, id: 99 } })
  mocks.likes.mockResolvedValue({ data: [{ id: 2, username: 'Liker', name_effect: 'wave', clan_tag: 'TAG' }], current_page: 1, last_page: 1, total: 1 })
  mocks.sync.mockResolvedValue({ posts: [post] })
  mocks.show.mockResolvedValue({ post })
  mocks.preferences.mockResolvedValue({ hidden: [] })
  mocks.preference.mockResolvedValue({ ok: true })
  mocks.view.mockResolvedValue({ views_count: 7 })
  mocks.like.mockResolvedValue({ liked: true, likes_count: 1 })
  mocks.comments.mockResolvedValue({ data: [], current_page: 1, last_page: 1 })
  mocks.comment.mockResolvedValue({ comment: { id: 10, body: 'Привет', author: post.author, created_at: post.created_at, can_delete: true } })
  if (!HTMLDialogElement.prototype.showModal) HTMLDialogElement.prototype.showModal = function () {}
  if (!HTMLDialogElement.prototype.close) HTMLDialogElement.prototype.close = function () {}
  vi.spyOn(HTMLDialogElement.prototype, 'showModal').mockImplementation(function () { this.setAttribute('open', '') })
  vi.spyOn(HTMLDialogElement.prototype, 'close').mockImplementation(function () { this.removeAttribute('open') })
  URL.createObjectURL = vi.fn(() => 'blob:preview'); URL.revokeObjectURL = vi.fn()
  feedComposer.open = false
})
afterEach(() => { wrapper?.unmount(); document.body.innerHTML = ''; vi.restoreAllMocks() })
describe('feed composer', () => {
  it('publishes an image without text, with the selected clan identity and exactly one attachment', async () => {
    wrapper = mount(FeedComposerDialog, options)
    openFeedComposer({ clanId: 9 }); await flushPromises()
    expect(wrapper.find('select').element.value).toBe('9')
    const input = wrapper.find('input[type="file"]')
    const file = new File(['image'], 'photo.png', { type: 'image/png' })
    Object.defineProperty(input.element, 'files', { configurable: true, value: [file] })
    await input.trigger('change')
    expect(wrapper.find('img').attributes('src')).toBe('blob:preview')
    await wrapper.find('form').trigger('submit'); await flushPromises()
    const data = mocks.create.mock.calls[0][0]
    expect(data.get('body')).toBe(''); expect(data.get('clan_id')).toBe('9')
    expect(data.getAll('attachment')).toHaveLength(1)
    expect(feedComposer.open).toBe(false)
    expect(URL.revokeObjectURL).toHaveBeenCalledWith('blob:preview')
  })
  it('rejects files over 20 MB before uploading and retains text on a server error', async () => {
    wrapper = mount(FeedComposerDialog, options); openFeedComposer(); await flushPromises()
    const input = wrapper.find('input[type="file"]'), file = new File(['x'], 'large.png', { type: 'image/png' })
    Object.defineProperty(file, 'size', { value: 20 * 1024 * 1024 + 1 })
    Object.defineProperty(input.element, 'files', { configurable: true, value: [file] })
    await input.trigger('change'); expect(wrapper.text()).toContain('не больше 20 МБ')
    expect(mocks.create).not.toHaveBeenCalled()
    mocks.create.mockRejectedValueOnce({ message: 'Не удалось сохранить' })
    await wrapper.find('textarea').setValue('Мой черновик')
    await wrapper.find('form').trigger('submit'); await flushPromises()
    expect(wrapper.find('textarea').element.value).toBe('Мой черновик')
    expect(wrapper.find('[role="alert"]').text()).toBe('Не удалось сохранить')
  })
  it('accepts a dragged file and pastes images, rejecting multiple files without losing the attachment', async () => {
    wrapper = mount(FeedComposerDialog, options); openFeedComposer(); await flushPromises()
    const image = new File(['image'], 'drop.png', { type: 'image/png' })
    await wrapper.find('dialog').trigger('dragenter', { dataTransfer: { types: ['Files'] } })
    expect(wrapper.find('.feed-composer__dropzone').text()).toContain('Отпусти файл')
    await wrapper.find('dialog').trigger('drop', { dataTransfer: { files: [image] } })
    expect(wrapper.find('.feed-composer__file-info').text()).toContain('drop.png')
    await wrapper.find('dialog').trigger('drop', { dataTransfer: { files: [image, image] } })
    expect(wrapper.find('[role="alert"]').text()).toContain('только один файл')
    expect(wrapper.find('.feed-composer__file-info').text()).toContain('drop.png')
    await wrapper.find('button[aria-label="Убрать вложение"]').trigger('click')
    expect(wrapper.find('.feed-composer__preview').exists()).toBe(false)
    await wrapper.find('textarea').trigger('paste', { clipboardData: { files: [image] } })
    expect(wrapper.find('.feed-composer__file-info').text()).toContain('drop.png')
    await wrapper.find('form').trigger('submit'); await flushPromises()
    expect(mocks.create.mock.calls[0][0].get('attachment').name).toBe('drop.png')
  })
  it('shares the original rather than creating nested reposts or uploading another attachment', async () => {
    wrapper = mount(FeedComposerDialog, options)
    openFeedComposer({ source: { ...post, id: 6, is_repost: true, original: post } }); await flushPromises()
    expect(wrapper.find('input[type="file"]').exists()).toBe(false)
    await wrapper.find('form').trigger('submit'); await flushPromises()
    expect(mocks.create.mock.calls[0][0].get('original_post_id')).toBe('5')
  })
})
describe('feed posts and pagination', () => {
  it('renders escaped text, updates likes and adds comments without reloading the page', async () => {
    wrapper = mount(FeedPostCard, { ...options, props: { post } })
    expect(wrapper.find('script').exists()).toBe(false); expect(wrapper.text()).toContain('<script>')
    await wrapper.find('button[aria-pressed]').trigger('click'); await flushPromises()
    expect(mocks.like).toHaveBeenCalledWith(5, true)
    expect(wrapper.find('button[aria-pressed]').attributes('aria-pressed')).toBe('true')
    await wrapper.find('.feed-post__actions button[aria-expanded]').trigger('click'); await flushPromises()
    await wrapper.find('textarea').setValue('Привет')
    await wrapper.find('form').trigger('submit'); await flushPromises()
    expect(mocks.comment).toHaveBeenCalledWith(5, 'Привет', null)
    expect(wrapper.find('.feed-comment').text()).toContain('Привет')
  })
  it('loads replies, targets a reply author and keeps the editor below the thread', async () => {
    const root = { id: 21, parent_id: null, body: 'Корневой', replies_count: 1, author: { ...post.author, name_effect: 'wave', clan_tag: 'TAG' }, created_at: post.created_at }
    const reply = { id: 22, parent_id: 21, body: 'Первый ответ', replies_count: 0, author: { id: 2, username: 'Other' }, created_at: post.created_at }
    mocks.comments.mockResolvedValueOnce({ data: [root], current_page: 1, last_page: 1 }).mockResolvedValueOnce({ data: [reply], current_page: 1, last_page: 1 })
    wrapper = mount(FeedPostCard, { ...options, props: { post: { ...post, comments_count: 2 } } })
    await wrapper.find('.feed-post__actions button[aria-expanded]').trigger('click'); await flushPromises()
    await wrapper.find('.feed-comments__replies-toggle').trigger('click'); await flushPromises()
    expect(wrapper.find('.feed-comments__replies').text()).toContain('Первый ответ')
    expect(wrapper.find('.name-fx--wave').exists()).toBe(true)
    expect(wrapper.find('.username__tag').text()).toBe('[TAG]')
    const replyButton = wrapper.findAll('.feed-comments__replies button').find(b => b.text() === 'Ответить')
    await replyButton.trigger('click'); await flushPromises()
    expect(wrapper.find('.feed-comments__reply-context').text()).toContain('Other')
    mocks.comment.mockResolvedValueOnce({ comment: { ...reply, id: 23, body: 'Ответ на ответ', reply_to: { id: 2, username: 'Other' } } })
    await wrapper.find('textarea').setValue('Ответ на ответ'); await wrapper.find('form').trigger('submit'); await flushPromises()
    expect(mocks.comment).toHaveBeenCalledWith(5, 'Ответ на ответ', 22)
    expect(wrapper.find('.feed-comments__replies').text()).toContain('Ответ на ответ')
    expect(wrapper.find('.feed-comments__list').element.compareDocumentPosition(wrapper.find('form').element) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy()
  })
  it('linkifies post and comment URLs without interpreting HTML', async () => {
    wrapper = mount(FeedPostCard, { ...options, props: { post: { ...post, body: 'Смотри https://example.com/a. <script>alert(1)</script>' } } })
    const link = wrapper.find('a.linkified')
    expect(link.attributes('href')).toBe('https://example.com/a')
    expect(link.attributes('target')).toBe('_blank')
    expect(link.attributes('rel')).toContain('noopener')
    expect(wrapper.find('script').exists()).toBe(false)
  })
  it('opens the likes list separately from toggling a like', async () => {
    wrapper = mount(FeedPostCard, { ...options, props: { post: { ...post, likes_count: 1 } } })
    await wrapper.find('.feed-post__like-count').trigger('click'); await flushPromises()
    expect(mocks.likes).toHaveBeenCalledWith(5, 1)
    expect(mocks.like).not.toHaveBeenCalled()
    expect(wrapper.find('.feed-likes-dialog').text()).toContain('Liker')
    expect(wrapper.find('.feed-likes-dialog .name-fx--wave').exists()).toBe(true)
  })
  it('counts only a visible post after one second and cleans up its observer', async () => {
    vi.useFakeTimers()
    let callback
    const disconnect = vi.fn()
    vi.stubGlobal('IntersectionObserver', class { constructor(cb) { callback = cb } observe() {} disconnect() { disconnect() } })
    try {
      wrapper = mount(FeedPostCard, { ...options, props: { post } })
      callback([{ isIntersecting: true, intersectionRatio: 1 }])
      await vi.advanceTimersByTimeAsync(500)
      callback([{ isIntersecting: false, intersectionRatio: 0 }])
      await vi.advanceTimersByTimeAsync(1000)
      expect(mocks.view).not.toHaveBeenCalled()
      callback([{ isIntersecting: true, intersectionRatio: 1 }])
      await vi.advanceTimersByTimeAsync(1000); await flushPromises()
      expect(mocks.view).toHaveBeenCalledTimes(1)
      expect(wrapper.find('.feed-post__views').text()).toBe('7')
      expect(disconnect).toHaveBeenCalled()
    } finally { vi.useRealTimers(); vi.unstubAllGlobals() }
  })
  it('opens images in an in-page viewer and closes with Escape', async () => {
    wrapper = mount(FeedPostCard, { ...options, props: { post: { ...post, attachment: { kind: 'image', url: '/photo.png', name: 'Фото' } } } })
    expect(wrapper.find('a.feed-content__image').exists()).toBe(false)
    await wrapper.find('button.feed-content__image').trigger('click'); await flushPromises()
    expect(wrapper.find('.feed-image-viewer').attributes()).toHaveProperty('open')
    expect(wrapper.find('.feed-image-viewer img').attributes('src')).toBe('/photo.png')
    await wrapper.find('.feed-image-viewer').trigger('cancel'); await flushPromises()
    expect(wrapper.find('.feed-image-viewer').exists()).toBe(false)
  })
  it('updates live counts and comments while preserving the comment draft', async () => {
    vi.useFakeTimers()
    let receive
    window.Echo = { channel: () => ({ listen: (name, fn) => { receive = fn }, stopListening: vi.fn() }), leaveChannel: vi.fn() }
    try {
      wrapper = mount(FeedPostCard, { ...options, props: { post } })
      await wrapper.find('.feed-post__actions button[aria-expanded]').trigger('click'); await flushPromises()
      await wrapper.find('textarea').setValue('Не потеряй мой черновик')
      mocks.show.mockResolvedValue({ post: { ...post, likes_count: 7, comments_count: 1, views_count: 20 } })
      mocks.comments.mockResolvedValue({ data: [{ id: 33, body: 'Комментарий из другой вкладки', replies_count: 0, author: post.author, created_at: post.created_at }], current_page: 1, last_page: 1 })
      receive({ post_id: 5, kind: 'comment' })
      await vi.advanceTimersByTimeAsync(300); await flushPromises()
      expect(wrapper.find('.feed-post__like-count').text()).toBe('7')
      expect(wrapper.find('.feed-post__views').text()).toBe('20')
      expect(wrapper.find('.feed-comments__list').text()).toContain('Комментарий из другой вкладки')
      expect(wrapper.find('textarea').element.value).toBe('Не потеряй мой черновик')
    } finally { wrapper?.unmount(); wrapper = null; vi.useRealTimers() }
  })
  it('adds new live publications without clearing loaded posts and unsubscribes on unmount', async () => {
    vi.useFakeTimers()
    let receive
    const leave = vi.fn()
    window.Echo = { channel: () => ({ listen: (name, fn) => { receive = fn }, stopListening: vi.fn() }), leaveChannel: leave }
    try {
      mocks.list.mockResolvedValueOnce({ posts: [post], has_more: false, snapshot: 'first', page: 1 })
      wrapper = mount(FeedList, { ...options, props: { fullFeed: true }, global: { ...options.global, stubs: { ...options.global.stubs, FeedPostCard: { props: ['post'], template: '<article>{{ post.id }} {{ post.likes_count }}</article>' } } } })
      await flushPromises()
      mocks.list.mockResolvedValueOnce({ posts: [{ ...post, id: 9 }, { ...post, likes_count: 2 }], has_more: false, snapshot: 'next', page: 1 })
      receive({ post_id: 9, kind: 'created' }); await vi.advanceTimersByTimeAsync(300); await flushPromises()
      expect(wrapper.findAll('article').map(el => el.text())).toEqual(['9 0', '5 2'])
      wrapper.unmount(); wrapper = null
      expect(leave).toHaveBeenCalledWith('feed')
    } finally { vi.useRealTimers() }
  })
  it('shows native video controls and a removed-original placeholder', () => {
    wrapper = mount(FeedPostCard, { ...options, props: { post: { ...post, is_repost: true, original: null, attachment: { kind: 'video', url: '/video.mp4', size: 1024 } } } })
    expect(wrapper.find('video').attributes()).toHaveProperty('controls')
    expect(wrapper.find('video').attributes('autoplay')).toBeUndefined()
    expect(wrapper.text()).toContain('Оригинальная запись удалена')
  })
  it('shows a friends tab and requests the friends-only stream', async () => {
    mocks.list.mockResolvedValue({ posts: [], has_more: false, before: null })
    wrapper = mount(FeedList, { ...options, props: { fullFeed: true } })
    await flushPromises()
    const tab = wrapper.findAll('.feed-list__tabs button').find(button => button.text() === 'Друзья')
    expect(tab).toBeTruthy(); await tab.trigger('click'); await flushPromises()
    expect(mocks.list.mock.calls.at(-1)[0].sort).toBe('friends')
    expect(wrapper.text()).toContain('У друзей пока нет публикаций')
  })
  it('updates only affected rows without refreshing recommendations on every like', async () => {
    vi.useFakeTimers()
    let receive
    window.Echo = { channel: () => ({ listen: (name, fn) => { receive = fn }, stopListening: vi.fn() }), leaveChannel: vi.fn() }
    try {
      mocks.list.mockResolvedValue({ posts: [post], has_more: false, snapshot: 'first', page: 1 })
      wrapper = mount(FeedList, { ...options, props: { fullFeed: true }, global: { ...options.global, stubs: { ...options.global.stubs, FeedPostCard: { props: ['post'], template: '<article>{{ post.likes_count }}</article>' } } } })
      await flushPromises(); mocks.list.mockClear(); mocks.sync.mockClear()
      mocks.sync.mockResolvedValue({ posts: [{ ...post, likes_count: 9 }] })
      receive({ post_id: 5, kind: 'reaction' }); await vi.advanceTimersByTimeAsync(300); await flushPromises()
      expect(mocks.list).not.toHaveBeenCalled()
      expect(mocks.show).not.toHaveBeenCalled()
      expect(mocks.sync.mock.calls[0][0]).toEqual([5])
      expect(wrapper.find('article').text()).toBe('9')
    } finally { wrapper?.unmount(); wrapper = null; vi.useRealTimers() }
  })
  it('uses the server snapshot for the next page and deduplicates results', async () => {
    mocks.list.mockResolvedValueOnce({ posts: [post], has_more: true, snapshot: 'snapshot-token', page: 1 })
      .mockResolvedValueOnce({ posts: [post, { ...post, id: 8 }], has_more: false, snapshot: 'snapshot-token', page: 2 })
    wrapper = mount(FeedList, { ...options, props: { fullFeed: true }, global: { ...options.global, stubs: { ...options.global.stubs, FeedPostCard: { props: ['post'], template: '<article>{{ post.id }}</article>' } } } })
    await flushPromises(); wrapper.findComponent(FeedVirtualList).vm.$emit('more'); await flushPromises()
    expect(mocks.list.mock.calls[1][0]).toMatchObject({ snapshot: 'snapshot-token', page: 2 })
    expect(wrapper.findAll('article')).toHaveLength(2)
  })
  it('edits a post without losing the draft on error and marks the saved version', async () => {
    wrapper = mount(FeedPostCard, { ...options, props: { post: { ...post, can_edit: true } } })
    await wrapper.find('[aria-label="Действия с постом"]').trigger('click')
    await wrapper.findAll('button').find(b => b.text() === 'Редактировать').trigger('click')
    await wrapper.find('.feed-edit textarea').setValue('Исправленный текст')
    mocks.update.mockRejectedValueOnce({ message: 'Повтори позже' })
    await wrapper.find('.feed-edit').trigger('submit'); await flushPromises()
    expect(wrapper.find('.feed-edit textarea').element.value).toBe('Исправленный текст')
    mocks.update.mockResolvedValueOnce({ post: { ...post, body: 'Исправленный текст', can_edit: true, edited_at: post.created_at } })
    await wrapper.find('.feed-edit').trigger('submit'); await flushPromises()
    expect(mocks.update).toHaveBeenLastCalledWith(5, 'Исправленный текст')
    expect(wrapper.find('.feed-edit').exists()).toBe(false)
    expect(wrapper.text()).toContain('изменено')
  })
  it('edits a comment in place without submitting a new comment', async () => {
    const comment = { id: 17, body: 'Старый', author: post.author, created_at: post.created_at, can_edit: true }
    mocks.comments.mockResolvedValue({ data: [comment], current_page: 1, last_page: 1 })
    mocks.updateComment.mockResolvedValue({ comment: { ...comment, body: 'Новый', edited_at: post.created_at } })
    wrapper = mount(FeedPostCard, { ...options, props: { post } })
    await wrapper.find('.feed-post__actions button[aria-expanded]').trigger('click'); await flushPromises()
    await wrapper.findAll('button').find(b => b.text() === 'Изменить').trigger('click')
    await wrapper.find('.feed-comment-edit textarea').setValue('Новый')
    await wrapper.find('.feed-comment-edit').trigger('submit'); await flushPromises()
    expect(mocks.updateComment).toHaveBeenCalledWith(17, 'Новый')
    expect(mocks.comment).not.toHaveBeenCalled()
    expect(wrapper.find('.feed-comment').text()).toContain('Новый')
    expect(wrapper.find('.feed-comment').text()).toContain('изменено')
  })
  it('follows a publisher and immediately offers unsubscribe in its menu', async () => {
    wrapper = mount(FeedPostCard, { ...options, props: { post: { ...post, author: { id: 2, username: 'Other' } } } })
    await wrapper.find('[aria-label="Действия с постом"]').trigger('click')
    await wrapper.findAll('button').find(b => b.text() === 'Подписаться').trigger('click'); await flushPromises()
    expect(mocks.preference).toHaveBeenCalledWith('follow_user', 2, true)
    await wrapper.find('[aria-label="Действия с постом"]').trigger('click')
    expect(wrapper.text()).toContain('Отписаться')
  })
  it('offers subscriptions and supports undoing a hidden publication', async () => {
    mocks.list.mockResolvedValue({ posts: [], has_more: false })
    wrapper = mount(FeedList, { ...options, props: { fullFeed: true } }); await flushPromises()
    await wrapper.findAll('.feed-list__tabs button').find(b => b.text() === 'Подписки').trigger('click'); await flushPromises()
    expect(mocks.list.mock.calls.at(-1)[0].sort).toBe('following')
    window.dispatchEvent(new CustomEvent('apex:feed-preference', { detail: { kind: 'hide_post', target_id: 5, enabled: true } })); await flushPromises()
    expect(wrapper.find('.feed-list__notice').text()).toContain('Публикация скрыта')
    await wrapper.findAll('.feed-list__notice button').find(b => b.text() === 'Отменить').trigger('click'); await flushPromises()
    expect(mocks.preference).toHaveBeenCalledWith('hide_post', 5, false)
    expect(wrapper.find('.feed-list__notice').exists()).toBe(false)
  })
  it('restores a hidden author from account preferences', async () => {
    mocks.list.mockResolvedValue({ posts: [], has_more: false })
    mocks.preferences.mockResolvedValue({ hidden: [{ kind: 'hide_user', target_id: 2, name: 'Other' }] })
    wrapper = mount(FeedList, { ...options, props: { fullFeed: true } }); await flushPromises()
    await wrapper.find('.feed-preferences__toggle').trigger('click'); await flushPromises()
    expect(wrapper.find('.feed-preferences__panel').text()).toContain('Other')
    await wrapper.find('.feed-preferences li button').trigger('click'); await flushPromises()
    expect(mocks.preference).toHaveBeenCalledWith('hide_user', 2, false)
    expect(wrapper.find('.feed-preferences__panel').text()).toContain('Ты пока никого не скрывал')
  })

})
