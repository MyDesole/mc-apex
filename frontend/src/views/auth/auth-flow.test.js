import { mount, flushPromises } from '@vue/test-utils'
import { createPinia } from 'pinia'
import { createRouter, createMemoryHistory } from 'vue-router'
import { expect, it, vi } from 'vitest'
import LoginView from './LoginView.vue'
import RegisterView from './RegisterView.vue'
import { useAuthStore } from '@/stores/core/auth.js'
async function setup(View, path) {
  const pinia = createPinia(); const auth = useAuthStore(pinia)
  const router = createRouter({ history: createMemoryHistory(), routes: [{ path: '/login', component: LoginView }, { path: '/register', component: RegisterView }, { path: '/', component: { template: '<div />' } }, { path: '/:pathMatch(.*)*', component: { template: '<div />' } }] })
  await router.push(path); await router.isReady()
  const wrapper = mount(View, { global: { plugins: [pinia, router] } })
  return { wrapper, auth, router }
}
it('preserves the application destination through login and registration links', async () => {
  const { wrapper, auth, router } = await setup(LoginView, '/login?redirect=%2F%3FtierTest%3D1')
  expect(wrapper.get('.auth-tabs a[href^="/register"]').attributes('href')).toContain('redirect=')
  vi.spyOn(auth, 'login').mockResolvedValue({})
  await wrapper.get('input[autocomplete="username"]').setValue('Player')
  await wrapper.get('input[autocomplete="current-password"]').setValue('password123')
  await wrapper.get('form').trigger('submit'); await flushPromises()
  expect(router.currentRoute.value.fullPath).toBe('/?tierTest=1')
})
it('keeps email verification and referral code through all three registration steps', async () => {
  const { wrapper, auth, router } = await setup(RegisterView, '/register?ref=streamer&redirect=%2F%3FtierTest%3D1')
  vi.spyOn(auth, 'sendVerificationCode').mockResolvedValue({ email: 'player@example.org' })
  vi.spyOn(auth, 'verifyCode').mockResolvedValue({})
  const register = vi.spyOn(auth, 'register').mockResolvedValue({})
  expect(auth.referralCode).toBe('STREAMER')
  await wrapper.get('input[type="email"]').setValue('player@example.org')
  await wrapper.get('form').trigger('submit'); await flushPromises()
  expect(wrapper.get('.auth-step-label').text()).toContain('2')
  await wrapper.get('input[autocomplete="one-time-code"]').setValue('123456')
  await wrapper.get('form').trigger('submit'); await flushPromises()
  expect(wrapper.get('.auth-step-label').text()).toContain('3')
  await wrapper.get('input[autocomplete="username"]').setValue('Player')
  const passwords = wrapper.findAll('input[autocomplete="new-password"]')
  await passwords[0].setValue('password123'); await passwords[1].setValue('password123')
  await wrapper.get('form').trigger('submit'); await flushPromises()
  expect(register).toHaveBeenCalledWith('Player', 'password123', 'password123', 'pvp')
  expect(router.currentRoute.value.fullPath).toBe('/?tierTest=1')
})
