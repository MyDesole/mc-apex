<script setup>
import AuthScene from '@/components/core/AuthScene.vue'
import { ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { useAuthStore } from '@/stores/core/auth.js'

const router = useRouter()
const route = useRoute()
const auth = useAuthStore()

const login = ref('')
const password = ref('')
const remember = ref(false)

const error = ref('')
const fieldErrors = ref({})

async function submit() {
    if (auth.loading) return
    error.value = ''
    fieldErrors.value = {}

    try {
        await auth.login(
            login.value,
            password.value,
            remember.value
        )

        const redirect = route.query.redirect || '/'

        router.push(redirect)
    } catch (e) {
        fieldErrors.value = e.errors || {}
        error.value = e.message || 'Не удалось войти.'
    }
}
</script>

<template>
    <AuthScene>
        <section class="auth-card">
            <nav class="auth-tabs" aria-label="Аккаунт">
        <RouterLink :to="{ path: '/login', query: route.query.redirect ? { redirect: route.query.redirect } : {} }" aria-current="page">Вход</RouterLink>
        <RouterLink :to="{ path: '/register', query: route.query.redirect ? { redirect: route.query.redirect } : {} }">Регистрация</RouterLink>
      </nav>

            <div class="auth-heading">
                <h1>С возвращением</h1>
                <p>Твой рейтинг, команда и результаты — на месте.</p>
            </div>

            <form @submit.prevent="submit">
                <label class="field">
                    <span>Логин или Email</span>

                    <input
                        v-model="login"
                        type="text"
                        autocomplete="username"
                        required
                        placeholder="username или email"
                    >
                </label>

                <label class="field">
                    <span>Пароль</span>

                    <input
                        v-model="password"
                        type="password"
                        autocomplete="current-password"
                        required
                        placeholder="••••••••"
                    >
                </label>

                <div class="auth-options">
                    <label class="checkbox">
                        <input
                            v-model="remember"
                            type="checkbox"
                        >
                        <span>Запомнить меня</span>
                    </label>

                  <RouterLink to="/forgot-password">Забыли пароль?</RouterLink>
                </div>

                <div
                    v-if="error"
                    class="auth-error" role="alert"
                >
                    {{ error }}
                </div>

                <button
                    class="auth-submit"
                    type="submit"
                    :disabled="auth.loading"
                >
                    {{ auth.loading ? 'Входим...' : 'Войти' }}
                </button>
            </form>

            <div class="auth-footer">
                Нет аккаунта?

                <RouterLink :to="{ path: '/register', query: route.query.redirect ? { redirect: route.query.redirect } : {} }">
                    Создать аккаунт
                </RouterLink>
            </div>
        </section>
    </AuthScene>
</template>
