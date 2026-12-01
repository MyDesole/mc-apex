<script setup>
import {computed,defineAsyncComponent} from 'vue'
import {RouterLink} from 'vue-router'
import {useAuthStore} from '@/stores/core/auth.js'
const auth=useAuthStore()
const allowed=computed(()=>Boolean(auth.user))
const WorldView=defineAsyncComponent(()=>import('./WorldView.vue'))
</script>
<template>
 <WorldView v-if="allowed"/>
 <section v-else class="world-development" aria-labelledby="world-development-title">
  <div class="world-development__card">
   <h1 id="world-development-title">Мир APEX</h1>
   <p>Войдите в аккаунт, чтобы открыть карту и играть со своими питомцами.</p>
   <RouterLink :to="{ name: 'login', query: { redirect: $route.fullPath } }">Войти <span aria-hidden="true">↗</span></RouterLink>
  </div>
 </section>
</template>
<style scoped>
.world-development{min-height:65dvh;display:grid;place-items:center;padding:48px 20px;background:radial-gradient(ellipse at 50% 40%,#7051ac12,transparent 65%)}
.world-development__card{width:min(100%,620px);padding:44px;border:1px solid #9a83c42b;border-radius:14px;background:#141321}
.world-development h1{font-size:clamp(30px,5vw,44px);line-height:1.15;letter-spacing:-1px;margin:24px 0 14px;color:#f3f0fa}
.world-development p{font-size:15px;line-height:1.8;margin:0;color:#a7a3b7;max-width:430px}
.world-development a{display:inline-flex;align-items:center;gap:26px;margin-top:30px;padding:11px 16px;background:#a987e1;border:1px solid #c0a0ee;border-radius:6px;color:#181122;text-decoration:none;font-size:13px;font-weight:600}
.world-development a:hover{background:#bd9bea}.world-development a:focus-visible{outline:2px solid #dbc5ff;outline-offset:4px}
@media(max-width:600px){.world-development__card{padding:28px 24px}.world-development{padding:32px 16px}}
</style>
