export function canAccessRoles(role, roles) {
  return !roles || roles.includes(role) || (role === 'curator' && roles.includes('admin'))
}

export function canAccessStaff(user, roles, panel = false) {
  const access = user?.staff_access
  if (!access) return canAccessRoles(user?.role, roles)
  if (panel) return access.owner || access.permissions.length > 0
  return !roles || (access.owner && roles.includes('admin')) ||
    (roles.includes(user.role) && !['admin', 'curator'].includes(user.role))
}

export function createAuthGuard(auth, ready) {
  return async (to) => {
    const meta = to.meta || {}
    if (meta.auth || meta.requiresAuth || meta.guest || meta.role) await ready
    if ((meta.auth || meta.requiresAuth) && !auth.isAuthenticated) {
      return { name:'login', query:{redirect:to.fullPath} }
    }
    if (!canAccessStaff(auth.user, meta.role, to.name === 'admin')) return { name:'home' }
    if (meta.guest && auth.isAuthenticated) return { name:'home' }
  }
}
