<script setup>
import { ref } from 'vue'

import { features, performance, screenshots } from './client-details.js'

import { clientDevlog } from '../../../../launcher/resources/client/devlog.js'

const releases = clientDevlog()
const activeScreenshot = ref(0)
const screenshotDialog = ref(null)
const screenshotSrc = (shot) => `/images/client/${shot.file}.webp`

function changeScreenshot(offset) {
  activeScreenshot.value = (activeScreenshot.value + offset + screenshots.length) % screenshots.length
}
</script>

<template>
  <div class="client-page">
    <section class="client-hero" aria-labelledby="client-title">
      <picture class="client-hero-art" aria-hidden="true">
        <source media="(max-width: 700px)" srcset="/images/client/fortress-mobile.webp">
        <img src="/images/client/fortress.webp" width="1536" height="1024" alt="" fetchpriority="high">
      </picture>
      <div class="client-shell client-hero-inner">
        <div class="client-identity">
          <img src="/favicon-round.svg?v=2" width="32" height="32" alt="">
          <span>Minecraft Java 1.8.9</span>
          <span class="client-beta">Beta</span>
        </div>
        <h1 id="client-title">APEX <span>Client</span></h1>
        <p>Твой Minecraft для PvP. Настрой HUD, собери свою косметику и играй с друзьями.</p>
        <div class="client-actions">
          <a class="client-download" href="/api/launcher/download" download="APEX-Client-Setup.exe">
            <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3v12m-5-5 5 5 5-5M4 16v5h16v-5"/></svg>
            Скачать для Windows
          </a>
          <a class="client-gallery-link" href="#client-gallery">Скриншоты <span aria-hidden="true">↓</span></a>
        </div>
        <p class="client-platform">Windows 10 / 11 · 64 бит · <a href="#client-devlog">Что нового</a></p>
      </div>
    </section>

    <div class="client-shell">
      <section id="client-gallery" class="client-gallery" aria-labelledby="client-gallery-title">
        <div class="client-gallery-heading">
          <h2 id="client-gallery-title">Клиент изнутри</h2>
          <span>{{ activeScreenshot + 1 }} / {{ screenshots.length }}</span>
        </div>
        <button class="client-screenshot" type="button" :aria-label="'Увеличить скриншот «' + screenshots[activeScreenshot].title + '»'" @click="screenshotDialog.showModal()">
          <img :src="screenshotSrc(screenshots[activeScreenshot])" :alt="screenshots[activeScreenshot].alt" width="1280" height="865" loading="lazy">
          <span aria-hidden="true">Увеличить ↗</span>
        </button>
        <div class="client-thumbs" role="group" aria-label="Выбрать скриншот">
          <button v-for="(shot, index) in screenshots" :key="shot.file" type="button" :aria-pressed="activeScreenshot === index" @click="activeScreenshot = index">
            <img :src="screenshotSrc(shot)" alt="" width="1280" height="865" loading="lazy">
            <span>{{ shot.title }}</span>
          </button>
        </div>
        <Teleport to="body">
          <dialog ref="screenshotDialog" class="client-lightbox" aria-label="Скриншоты APEX Client" @click.self="screenshotDialog.close()" @keydown.left.prevent="changeScreenshot(-1)" @keydown.right.prevent="changeScreenshot(1)">
            <figure class="client-lightbox-content">
              <img :src="screenshotSrc(screenshots[activeScreenshot])" :alt="screenshots[activeScreenshot].alt">
              <figcaption class="client-lightbox-nav">
                <button type="button" aria-label="Предыдущий скриншот" @click="changeScreenshot(-1)">←</button>
                <span aria-live="polite">{{ screenshots[activeScreenshot].title }} · {{ activeScreenshot + 1 }} / {{ screenshots.length }}</span>
                <button type="button" aria-label="Следующий скриншот" @click="changeScreenshot(1)">→</button>
              </figcaption>
              <button class="client-lightbox-close" type="button" aria-label="Закрыть скриншот" autofocus @click="screenshotDialog.close()">×</button>
            </figure>
          </dialog>
        </Teleport>
      </section>

      <section class="client-performance" aria-labelledby="client-performance-title">
        <h2 id="client-performance-title">Оптимизация</h2>
        <div class="client-performance-grid">
          <article v-for="item in performance" :key="item.title">
            <h3>{{ item.title }}</h3>
            <p>{{ item.description }}</p>
          </article>
        </div>
      </section>

      <section class="client-feature-list" aria-labelledby="client-features-title">
        <h2 id="client-features-title">Что умеет APEX Client</h2>
        <details v-for="feature in features" :key="feature.title">
          <summary>{{ feature.title }}</summary>
          <ul><li v-for="item in feature.items" :key="item">{{ item }}</li></ul>
        </details>
      </section>

      <section id="client-devlog" class="client-devlog" aria-labelledby="client-devlog-title">
        <h2 id="client-devlog-title">Девлог</h2>
        <article v-for="release in releases" :key="release.id" class="client-release" :class="{ 'client-release--next': release.upcoming }">
          <span class="client-release-version">{{ release.version }}</span>
          <div>
            <h3>{{ release.title }}</h3>
            <ul><li v-for="item in release.items" :key="item">{{ item }}</li></ul>
          </div>
        </article>
      </section>

      <section class="client-start">
        <h2>Как начать</h2>
        <ol>
          <li>Запусти установщик APEX Client.</li>
          <li>Войди в аккаунт APEX. При желании перенеси ресурс-паки и настройки из Minecraft.</li>
          <li>Запусти игру и открой настройки модов через меню APEX.</li>
        </ol>
        <RouterLink to="/support">Помощь с установкой →</RouterLink>
      </section>
    </div>
  </div>
</template>

<style src="./ClientView.css"></style>
