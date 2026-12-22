<script setup>
defineProps({ scene: { type: String, required: true } })
</script>

<template>
  <div class="section-backdrop" aria-hidden="true">
    <picture :key="scene">
      <source media="(max-width: 760px)" :srcset="`/images/sections/${scene}-20261128-mobile.webp`" />
      <img :src="`/images/sections/${scene}-20261128.webp`" alt="" width="1672" height="941" decoding="async" />
    </picture>
  </div>
</template>

<style scoped>
.section-backdrop { position:fixed; inset:0; z-index:-1; overflow:hidden; pointer-events:none; background:#0b0c16; }
.section-backdrop picture,.section-backdrop img { display:block; width:100%; height:100%; }
.section-backdrop img { object-fit:cover; object-position:center top; }
.section-backdrop::after { content:''; position:absolute; inset:0; background:linear-gradient(180deg,#0b0c164d 0%,#0b0c1673 36%,#0b0c16b8 100%),radial-gradient(ellipse at center,#0b0c1626 25%,#0b0c1659 100%); }
@media(max-width:760px) { .section-backdrop img { object-position:54% top; } .section-backdrop::after { background:linear-gradient(180deg,#0b0c1673,#0b0c16a6 55%,#0b0c16cc); } }
</style>
