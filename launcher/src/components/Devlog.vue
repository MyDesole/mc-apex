<script setup>
import { computed } from 'vue'
import { clientDevlog } from '../../resources/client/devlog.js'

const props = defineProps({ language: String, installedVersion: String })
const entries = computed(() => clientDevlog(props.language))
</script>

<template>
  <section class="devlog">
    <article v-for="entry in entries" :key="entry.id" class="devlog-entry" :class="{ 'devlog-entry--next': entry.upcoming }">
      <div class="devlog-entry__meta">
        <span>{{ entry.version }}</span>
        <small v-if="entry.id === installedVersion">{{ language === 'en' ? 'Installed' : 'Установлено' }}</small>
      </div>
      <div class="devlog-entry__body">
        <h2>{{ entry.title }}</h2>
        <ul><li v-for="item in entry.items" :key="item">{{ item }}</li></ul>
      </div>
    </article>
  </section>
</template>

<style scoped>
.devlog {
  display: grid;
  gap: 12px;
  max-width: 860px;
  margin-bottom: 20px;
}
.devlog-entry {
  display: grid;
  grid-template-columns: minmax(100px, 120px) 1fr;
  gap: 24px;
  padding: 21px 24px;
  background: #17151e;
  border: 1px solid var(--border);
  border-radius: 12px;
}
.devlog-entry--next {
  background: linear-gradient(110deg, #211932 0%, #17151e 75%);
  border-color: #413557;
}
.devlog-entry__meta {
  display: grid;
  align-content: start;
  gap: 8px;
  color: #d5bee9;
  font-variant-numeric: tabular-nums;
  font-weight: 700;
}
.devlog-entry__meta small {
  color: var(--muted);
  font-weight: 400;
}
.devlog-entry__body h2 {
  margin: 0 0 10px;
  font-size: 17px;
}
.devlog-entry__body ul {
  margin: 0;
  padding-left: 17px;
  color: #bdb4ca;
  display: grid;
  gap: 7px;
  line-height: 1.55;
}
.devlog-entry__body li::marker {
  color: #9173bc;
}
</style>
