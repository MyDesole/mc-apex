<script setup>
import FeedList from '@/components/feed/FeedList.vue'
</script>
<template><main class="social-feed-page"><header><h1>Лента</h1></header><FeedList heading="Публикации" full-feed /></main></template>
<style scoped>.social-feed-page{max-width:1120px;margin:0 auto;padding:32px 24px 64px}.social-feed-page h1{font-size:32px;margin:0 0 12px}.social-feed-page>header>p{font-size:14px;line-height:1.7;color:var(--text-muted,#b1a6bf);margin:0}@media(max-width:600px){.social-feed-page{padding:24px 12px 48px}.social-feed-page h1{font-size:26px}}</style>
