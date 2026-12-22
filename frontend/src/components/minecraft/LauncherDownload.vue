<script setup>
defineProps({ compact: Boolean, direct: Boolean })
</script>

<template>
  <component :is="direct ? 'a' : 'RouterLink'" class="launcher-download" :class="{ 'launcher-download--compact': compact }" :to="direct ? undefined : '/client'" :href="direct ? '/api/launcher/download' : undefined" :download="direct ? 'APEX-Client-Setup.exe' : undefined">
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5" /></svg>
    <span>{{ direct ? 'Скачать клиент' : 'APEX Client' }}<em class="launcher-download__beta" title="Клиент находится в разработке">BETA</em><small v-if="!compact">В разработке · Windows 10 / 11 · 64 бит</small></span>
  </component>
</template>

<style scoped>
.launcher-download{display:inline-flex;align-items:center;gap:12px;padding:10px 16px;min-height:48px;border:1px solid #a68cc54d;border-radius:7px;background:#a78bfa12;color:var(--text-primary,#eee7f6);font-size:14px;font-weight:600;text-decoration:none;transition:background .15s}
.launcher-download__beta{display:inline-block;margin-left:7px;padding:2px 4px;border-radius:3px;background:#a72d3733;color:#ff838b;font-size:9px;font-weight:700;font-style:normal;vertical-align:middle;line-height:1.2}
.launcher-download:hover{background:#a78bfa24}
.launcher-download:focus-visible{outline:2px solid #bca3f5;outline-offset:3px}
.launcher-download svg{width:19px;height:19px;flex-shrink:0}
.launcher-download small{display:block;color:var(--text-muted,#b3a5c6);font-size:10px;font-weight:400;margin-top:3px}
.launcher-download--compact{min-height:32px;padding:5px 9px;gap:7px;font-size:12px;white-space:nowrap}
.launcher-download--compact svg{width:15px;height:15px}
@media(max-width:1100px){.launcher-download--compact{display:none}}
</style>
