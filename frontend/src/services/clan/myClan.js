import { api } from '@/services/core/api.js'

export const myClanApi = {
    thaw() { return api.post('/my-clan/thaw') },
    dashboard() {
        return api.get('/my-clan')
    },

    /** Обзор: объявление, отметки, уровень, цели недели, лента. */
    overview() {
        return api.get('/my-clan/overview')
    },

    /** Короткая сводка для меню: отметка, войны, заявки. */
    pulse() {
        return api.get('/my-clan/pulse')
    },

    checkIn() {
        return api.post('/my-clan/checkin')
    },

    updateMotd(text) {
        return api.put('/my-clan/motd', { text })
    },

    /** Оформление клана: текущее и каталог (что открыто на уровне клана). */
    buyCosmetic(item) { return api.post('/my-clan/style/purchase', { item }) },
    equipCosmetics(equipment) { return api.put('/my-clan/style/equipment', { equipment }) },
    style() {
        return api.get('/my-clan/style')
    },
    updateStyle(payload) {
        return api.put('/my-clan/style', payload)
    },

    /** Бусты за казну. */
    boosts() {
        return api.get('/my-clan/boosts')
    },
    buyBoost(key) {
        return api.post(`/my-clan/boosts/${key}`)
    },

    /** Награда в казну за выполненную цель недели. */
    claimGoal(goal) {
        return api.post(`/my-clan/goals/${goal}/claim`)
    },

    /** Казна: баланс, вкладчики, история. */
    treasury() {
        return api.get('/my-clan/treasury')
    },

    donate(amount) {
        return api.post('/my-clan/treasury/donate', { amount })
    },

    // Форум
    forum(params = {}) {
        const q = new URLSearchParams(params).toString()
        return api.get(`/my-clan/forum${q ? '?' + q : ''}`)
    },
    createTopic(payload) {
        return api.post('/my-clan/forum', payload)
    },
    topic(id) {
        return api.get(`/my-clan/forum/${id}`)
    },
    reply(topicId, body, parentId = null) {
        return api.post(`/my-clan/forum/${topicId}/reply`, { body, parent_id: parentId })
    },
    pinTopic(id) {
        return api.post(`/my-clan/forum/${id}/pin`)
    },
    lockTopic(id) {
        return api.post(`/my-clan/forum/${id}/lock`)
    },
    deleteTopic(id) {
        return api.delete(`/my-clan/forum/${id}`)
    },

    // Ресурсы
    resources(params = {}) {
        const q = new URLSearchParams(params).toString()
        return api.get(`/my-clan/resources${q ? '?' + q : ''}`)
    },
    uploadResource(payload) {
        const fd = new FormData()
        for (const [k, v] of Object.entries(payload)) {
            if (v === undefined || v === null) continue
            if (typeof v === 'boolean') fd.append(k, v ? '1' : '0')
            else fd.append(k, v)
        }
        return api.post('/my-clan/resources', fd)
    },
    downloadResource(id) {
        return api.post(`/my-clan/resources/${id}/download`)
    },
    deleteResource(id) {
        return api.delete(`/my-clan/resources/${id}`)
    },

    // Роли
    updateRole(userId, payload) {
        return api.post(`/my-clan/roles/${userId}`, payload)
    },
    kickMember(userId) {
        return api.delete(`/my-clan/members/${userId}`)
    },
    transferLeadership(userId) {
        return api.post(`/my-clan/transfer/${userId}`)
    },
}