import { api } from '@/services/core/api.js'
export const feedApi = {
  update: (id, body) => api.put(`/feed/posts/${id}`, { body }),
  updateComment: (id, body) => api.put(`/feed/comments/${id}`, { body }),
  preferences: () => api.get('/feed/preferences'),
  preference: (kind, target_id, enabled = true) => enabled ? api.put('/feed/preferences', { kind, target_id }) : api.delete('/feed/preferences', { body: JSON.stringify({ kind, target_id }) }),
  sync: (ids, filters = {}) => api.get('/feed/sync', { params: { ids, ...filters } }),
  likes: (id, page = 1) => api.get(`/feed/posts/${id}/likes`, { params: { page } }),
  view: id => api.post(`/feed/posts/${id}/view`),
  list: params => api.get('/feed/posts', { params }),
  show: id => api.get(`/feed/posts/${id}`),
  publishers: () => api.get('/feed/publishers'),
  create: data => api.post('/feed/posts', data),
  remove: id => api.delete(`/feed/posts/${id}`),
  like: (id, liked) => liked ? api.put(`/feed/posts/${id}/like`) : api.delete(`/feed/posts/${id}/like`),
  comments: (id, page = 1, parent_id = null) => api.get(`/feed/posts/${id}/comments`, { params: { page, parent_id } }),
  comment: (id, body, parent_id = null) => api.post(`/feed/posts/${id}/comments`, { body, parent_id }),
  removeComment: id => api.delete(`/feed/comments/${id}`),
}
