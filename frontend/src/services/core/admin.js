import { api } from '@/services/core/api.js'

export const adminApi = {
    projectAnalytics(period) {
        return api.get('/admin/project-analytics', { params: { period } })
    },
    staffPermissions(params = {}) {
        return api.get('/admin/staff-permissions', { params })
    },
    staffRoles() {
        return api.get('/admin/staff-roles')
    },
    saveStaffRole(id, role) {
        return id ? api.put('/admin/staff-roles/' + id, role) : api.post('/admin/staff-roles', role)
    },
    deleteStaffRole(id) {
        return api.delete('/admin/staff-roles/' + id)
    },
    assignStaffRoles(id, assignment) {
        return api.put('/admin/staff-roles/users/' + id, assignment)
    },

    // Дашборд, счётчики меню, досье
    dashboard() {
        return api.get('/admin/dashboard')
    },
    // Живое обновление дашборда: лента событий, онлайн, состояние сервера
    dashboardLive() {
        return api.get('/admin/dashboard/live')
    },
    counters() {
        return api.get('/admin/counters')
    },
    dossier(userId) {
        return api.get(`/admin/users/${userId}/dossier`)
    },
    resetDiscordCooldown(userId) {
        return api.delete('/admin/users/' + userId + '/discord/relink-cooldown')
    },
    searchPlayers(q) {
        return api.get('/admin/players/search', { params: { q } })
    },

    // Жалобы и журнал модерации
    reports(params = {}) {
        return api.get('/admin/reports', { params })
    },
    resolveReport(id, payload) {
        return api.post(`/admin/reports/${id}/resolve`, payload)
    },
    moderationLog(params = {}) {
        return api.get('/admin/moderation-log', { params })
    },

    // Действия с аккаунтом из досье
    playerAction(userId, action, payload = {}) {
        return api.post(`/admin/users/${userId}/${action}`, payload)
    },
    referrals() {
        return api.get('/admin/referrals')
    },

    // Ранги сервера (группы LuckPerms)
    ranks(userId) {
        return api.get(`/admin/users/${userId}/ranks`)
    },
    grantRank(userId, rank, days = null) {
        return api.post(`/admin/users/${userId}/ranks`, { rank, days })
    },
    revokeRank(userId, rank) {
        return api.delete(`/admin/users/${userId}/ranks/${rank}`)
    },
    rankSetup() {
        return api.get('/admin/server-ranks/setup')
    },

    // «Пульт»
    control() {
        return api.get('/admin/control')
    },
    updateControl(payload) {
        return api.put('/admin/control', payload)
    },
    giveaway(payload) {
        return api.post('/admin/control/giveaway', payload)
    },
    onlineNow() {
        return api.get('/admin/control/online')
    },
    promoCodes() {
        return api.get('/admin/control/promo-codes')
    },
    createPromo(payload) {
        return api.post('/admin/control/promo-codes', payload)
    },
    togglePromo(id) {
        return api.post(`/admin/control/promo-codes/${id}/toggle`)
    },
    deletePromo(id) {
        return api.delete(`/admin/control/promo-codes/${id}`)
    },
    giveItem(userId, shopItemId) {
        return api.post(`/admin/users/${userId}/give-item`, { shop_item_id: shopItemId })
    },

    // Инвентарь игрока в досье
    userInventory(userId) {
        return api.get(`/admin/users/${userId}/inventory`)
    },
    userInventoryEquip(userId, shopItemId, equip = true) {
        return api.post(`/admin/users/${userId}/inventory/items/${shopItemId}/${equip ? 'equip' : 'unequip'}`)
    },
    userInventoryQuantity(userId, rowId, quantity) {
        return api.put(`/admin/users/${userId}/inventory/${rowId}`, { quantity })
    },
    userInventoryRemove(userId, rowId) {
        return api.delete(`/admin/users/${userId}/inventory/${rowId}`)
    },
    userInventoryRerollPet(userId, rowId) {
        return api.post(`/admin/users/${userId}/inventory/${rowId}/reroll-pet`)
    },

    // Юзеры
    users(params = {}) {
        const q = new URLSearchParams(params).toString()
        return api.get(`/admin/users${q ? '?' + q : ''}`)
    },
    user(id) {
        return api.get(`/admin/users/${id}`)
    },
    ban(id, payload) {
        return api.post(`/admin/users/${id}/ban`, payload)
    },
    unban(id) {
        return api.post(`/admin/users/${id}/unban`)
    },
    setRole(id, role) {
        return api.post(`/admin/users/${id}/role`, { role })
    },

    // Ачивки
    grantAchievement(userId, achievementId) {
        return api.post(`/admin/users/${userId}/achievements/${achievementId}`)
    },
    revokeAchievement(userId, achievementId) {
        return api.delete(`/admin/users/${userId}/achievements/${achievementId}`)
    },

    // Аспекты
    updateAspects(userId, payload) {
        return api.put(`/admin/users/${userId}/aspects`, payload)
    },
    conductTierTest(userId, payload) {
        return api.post(`/admin/users/${userId}/tier-test`, payload)
    },

    // Кланы
    banClan(id, reason) {
        return api.post(`/admin/clans/${id}/ban`, { reason })
    },
    unbanClan(id) {
        return api.post(`/admin/clans/${id}/unban`)
    },
    removeClanAvatar(id) {
        return api.post(`/admin/clans/${id}/avatar/remove`)
    },
    removeClanCover(id) {
        return api.post(`/admin/clans/${id}/cover/remove`)
    },
    destroyClan(id) {
        return api.delete(`/admin/clans/${id}`)
    },

    // Комментарии
    comments(params = {}) {
        const q = new URLSearchParams(params).toString()
        return api.get(`/admin/comments${q ? '?' + q : ''}`)
    },
    deleteComment(id) {
        return api.delete(`/admin/comments/${id}`)
    },
    events(params = {}) {
        const q = new URLSearchParams(params).toString()
        return api.get(`/admin/clan-events${q ? '?' + q : ''}`)
    },
    deleteEvent(id) {
        return api.delete(`/admin/clan-events/${id}`)
    },
    clanStats(clanId, payload) {
        return api.post(`/admin/clans/${clanId}/stats`, payload)
    },
    setClanStats(clanId, payload) {
        return api.put(`/admin/clans/${clanId}/stats`, payload)
    },
    clans(params = {}) {
        const q = new URLSearchParams(params).toString()
        return api.get(`/admin/clans${q ? '?' + q : ''}`)
    },
    // Турниры
    tournaments(params = {}) {
        const q = new URLSearchParams(params).toString()
        return api.get(`/admin/tournaments${q ? '?' + q : ''}`)
    },
    createTournament(fd) {
        return api.post('/admin/tournaments', fd)
    },
    updateTournament(id, payload) {
        return api.put(`/admin/tournaments/${id}`, payload)
    },
    destroyTournament(id) {
        return api.delete(`/admin/tournaments/${id}`)
    },
    tournamentParticipants(id) {
        return api.get(`/admin/tournaments/${id}/participants`)
    },
    approveParticipant(tid, pid) {
        return api.post(`/admin/tournaments/${tid}/participants/${pid}/approve`)
    },
    removeParticipant(tid, pid) {
        return api.delete(`/admin/tournaments/${tid}/participants/${pid}`)
    },
    rejectParticipant(tid, pid) {
        return api.post(`/admin/tournaments/${tid}/participants/${pid}/reject`)
    },
    setSeeds(tid, seeds) {
        return api.post(`/admin/tournaments/${tid}/seeds`, { seeds })
    },
    tournamentMatches(tid) {
        return api.get(`/admin/tournaments/${tid}/matches`)
    },
    generateBracket(tid) {
        return api.post(`/admin/tournaments/${tid}/bracket/generate`)
    },
    updateMatch(tid, mid, payload) {
        return api.put(`/admin/tournaments/${tid}/matches/${mid}`, payload)
    },
    achievements(params = {}) {
        const q = new URLSearchParams(params).toString()
        return api.get(`/admin/achievements${q ? '?' + q : ''}`)
    },
    createAchievement(payload) {
        return api.post('/admin/achievements', payload)
    },
    updateAchievement(id, payload) {
        return api.put(`/admin/achievements/${id}`, payload)
    },
    destroyAchievement(id) {
        return api.delete(`/admin/achievements/${id}`)
    },

    // Главная страница
    siteSettings() {
        return api.get('/admin/site-settings')
    },
    updateSiteSettings(payload) {
        return api.put('/admin/site-settings', payload)
    },

// Новости
    newsList(params = {}) {
        const q = new URLSearchParams(params).toString()
        return api.get(`/admin/news${q ? '?' + q : ''}`)
    },
    createNews(payload) {
        const fd = new FormData()
        fd.append('_method', 'POST')
        for (const [k, v] of Object.entries(payload)) {
            if (v === undefined || v === null) continue
            if (typeof v === 'boolean') fd.append(k, v ? '1' : '0')
            else fd.append(k, v)
        }
        return api.post('/admin/news', fd)
    },
    updateNews(id, payload) {
        const fd = new FormData()
        fd.append('_method', 'PUT')
        for (const [k, v] of Object.entries(payload)) {
            if (v === undefined || v === null) continue
            if (typeof v === 'boolean') fd.append(k, v ? '1' : '0')
            else fd.append(k, v)
        }
        return api.post(`/admin/news/${id}`, fd)
    },
    destroyNews(id) {
        return api.delete(`/admin/news/${id}`)
    },

    // Верификация
    verifiedUsers(params = {}) {
        const q = new URLSearchParams(params).toString()
        return api.get(`/admin/users/verified${q ? '?' + q : ''}`)
    },
    verifyUser(id, reason = null) {
        return api.post(`/admin/users/${id}/verify`, { reason })
    },
    unverifyUser(id) {
        return api.post(`/admin/users/${id}/unverify`)
    },

    // Форум: модерация
    forumStats() {
        return api.get('/admin/forum/stats')
    },
    forumCategories() {
        return api.get('/admin/forum/categories')
    },
    createForumCategory(payload) {
        return api.post('/admin/forum/categories', payload)
    },
    updateForumCategory(id, payload) {
        return api.put(`/admin/forum/categories/${id}`, payload)
    },
    deleteForumCategory(id, force = false) {
        return api.delete(`/admin/forum/categories/${id}${force ? '?force=1' : ''}`)
    },
    forumTopics(params = {}) {
        const q = new URLSearchParams(params).toString()
        return api.get(`/admin/forum/topics${q ? '?' + q : ''}`)
    },
    pinForumTopic(id) {
        return api.post(`/admin/forum/topics/${id}/pin`)
    },
    lockForumTopic(id) {
        return api.post(`/admin/forum/topics/${id}/lock`)
    },
    deleteForumTopic(id) {
        return api.delete(`/admin/forum/topics/${id}`)
    },
    restoreForumTopic(id) {
        return api.post(`/admin/forum/topics/${id}/restore`)
    },
    deleteForumReply(id) {
        return api.delete(`/admin/forum/replies/${id}`)
    },

}