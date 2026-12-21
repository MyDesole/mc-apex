<script setup>
import FeedList from '@/components/feed/FeedList.vue'
import { notifyError } from '@/utils/toast.js'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

import PlayerCard from '@/components/players/PlayerCard.vue'
import TierTestHistory from '@/components/tiers/TierTestHistory.vue'
import ClanBadge from '@/components/clan/ClanBadge.vue'
import PlayerShowcase from '@/components/players/PlayerShowcase.vue'
import PlayerSeasons from '@/components/players/profile/PlayerSeasons.vue'
import PlayerRatingBreakdown from '@/components/players/profile/PlayerRatingBreakdown.vue'
import RankBadge from '@/components/players/RankBadge.vue'
import ProfileCustomizeModal from '@/components/players/ProfileCustomizeModal.vue'
import MinecraftLinkModal from '@/components/minecraft/MinecraftLinkModal.vue'
import TierTestForm from '@/components/tiers/TierTestForm.vue'
import BridgeTechniqueForm from '@/components/bridge/BridgeTechniqueForm.vue'
import BridgeTechniqueHistory from '@/components/bridge/BridgeTechniqueHistory.vue'

import { api } from '@/services/core/api.js'
import { tierTestsApi } from '@/services/tiers/tierTests.js'

import {
  activeTierTest,
  clearActiveTierTest,
  addCreatedTierTest,
  refreshTierTests,
} from '@/composables/tiers/tierTestState.js'

import { useAuthStore } from '@/stores/core/auth.js'
import { confirm } from '@/utils/dialog.js'

const auth = useAuthStore()

const user = computed(() => auth.user)

const clanMember = computed(() => {
  return auth.user?.clan_member ?? null
})

const rank = computed(() => {
  return auth.rank ?? {
    position: null,
    total: 0,
  }
})

const recommendations = ref([])

const bridge = ref({
  techniques: [],
  summary: {},
  rank: {
    position: null,
    total: 0,
  },
})

const profileMode = ref(user.value?.profile_mode ?? 'pvp')
const bridgeRank = ref(null)

const isBridgeProfile = computed(() => {
  return profileMode.value === 'bridge'
})

// Модалка подтверждения вида и ссылки на блоки: после подачи их надо обновить
const showBridgeForm = ref(false)
const bridgeHistory = ref(null)

/**
 * После подачи заявки обновляем историю и данные профиля: виды бриджа
 * показываются в карточке игрока, и им нужен свежий ответ.
 */
async function onBridgeCreated() {
  showBridgeForm.value = false

  bridgeHistory.value?.load()
  loadRecommendations()
}

/*
 * Сворачивание блоков. Главный блок вида профиля раскрыт, второй свёрнут:
 * в бридж-профиле это виды бриджа, в PvP — тир-тесты.
 */
const bridgeOpen = ref(true)
const tierTestsOpen = ref(false)
const bridgeHistoryOpened = ref(false)
watch(bridgeOpen, (open) => {
  if (open) bridgeHistoryOpened.value = true
})

watch(isBridgeProfile, (bridge) => {
  bridgeOpen.value = bridge
  tierTestsOpen.value = !bridge
}, { immediate: true })

/* =========================================================
   RECOMMENDATIONS + PROFILE MODE
========================================================= */

async function loadRecommendations() {
  if (!auth.user?.id) return

  try {
    const data = await api.get(
        `/players/${auth.user.id}`,
    )

    // Own and public pages use the same freshly loaded presentation data.
    if (data.user?.id === auth.user?.id) auth.user = { ...auth.user, ...data.user }
    if (data.rank) auth.rank = data.rank
    if ('rating' in data) auth.rating = data.rating

    recommendations.value =
        data.recommendations ?? []

    bridge.value =
        data.bridge ?? {
          techniques: [],
          summary: {},
          rank: {
            position: null,
            total: 0,
          },
        }

    profileMode.value =
        data.profile_mode ?? 'pvp'

    bridgeRank.value =
        data.bridge_rank ?? null
  } catch (e) {
    console.error(
        'Не удалось загрузить профиль:',
        e,
    )
    notifyError(e, 'Не удалось загрузить профиль. Обновите страницу.')

    recommendations.value = []
  }
}

/* =========================================================
   CUSTOMIZATION
========================================================= */

const showCustomize = ref(false)

// Профиль собран в конструкторе: витрина и факты стоят в его сетке
const builderOn = ref(false)

function onCustomizeUpdated() {
  showCustomize.value = false

  auth.fetchMe()
}

/* =========================================================
   TIER TEST
========================================================= */

const showTierTestForm = ref(false)

const activeTest = activeTierTest

const showActiveTestModal = ref(false)

function openTierTestForm() {
  if (activeTierTest.value) {
    showActiveTestModal.value = true

    return
  }

  showTierTestForm.value = true
}

function onTierTestCreated(created) {
  showTierTestForm.value = false

  addCreatedTierTest(created)

  auth.fetchMe()

  refreshTierTests()
}

const cancellingActive = ref(false)
const activeTestCancelError = ref('')

async function cancelActiveTest() {
  if (
      !activeTest.value
      || cancellingActive.value
  ) {
    return
  }

  const ok = await confirm(
      'Отменить заявку на тир-тест? Дождаться тестера будет нельзя.',
      {
        danger: true,
        confirmText: 'Отменить',
      },
  )

  if (!ok) return

  cancellingActive.value = true
  activeTestCancelError.value = ''

  try {
    await tierTestsApi.cancel(
        activeTest.value.id,
    )

    clearActiveTierTest()

    showActiveTestModal.value = false

    refreshTierTests()
  } catch (e) {
    activeTestCancelError.value =
        e.message || 'Не удалось отменить'
  } finally {
    cancellingActive.value = false
  }
}

/* =========================================================
   INIT
========================================================= */

/* ---------- Привязка ника по ссылке из плагина ---------- */

const route = useRoute()
const router = useRouter()

const linkNick = ref(null)

function openLinkFromQuery() {
  const nick = route.query.nick

  if (!nick || typeof nick !== 'string') {
    return
  }

  linkNick.value = nick

  // Убираем параметр из адреса: перезагрузка страницы не должна
  // открывать окно снова
  const query = { ...route.query }
  delete query.nick
  router.replace({ path: route.path, query })
}

onMounted(async () => {
  if (!auth.initialized) {
    await auth.fetchMe()
  }

  // Пришли по ссылке из плагина на сервере — сразу показываем окно привязки
  openLinkFromQuery()

  await Promise.all([loadRecommendations(), refreshTierTests()])
})
</script>

<template>
  <main class="profile-page">
    <template v-if="user">
      <div
          class="profile-page__ambient"
          aria-hidden="true"
      />

      <div
          class="profile-page__grid"
          aria-hidden="true"
      />

      <div
          class="profile-page__stars"
          aria-hidden="true"
      >
        <span class="star star--1" />
        <span class="star star--2" />
        <span class="star star--3" />
        <span class="star star--4" />
        <span class="star star--5" />
        <span class="star star--6" />
      </div>

      <header class="profile-header">
        <div class="profile-header__main">
          <div>
            <h1>Мой профиль</h1>
            <p>Тир, аспекты, ачивки и настройка оформления</p>
          </div>

          <div class="profile-header__actions">
            <RouterLink :to="{ name: 'discord-settings' }" class="btn btn-secondary">Discord</RouterLink>
            <RouterLink :to="{ name: 'user', params: { id: user.username }, query: { preview: '1' } }" class="btn btn-secondary">
              Как видят другие
            </RouterLink>
          </div>
        </div>
      </header>

      <section class="player-section">
        <PlayerCard
            :user="user"
            editable
            :recommendations="recommendations"
            :my-recommendation="null"
            :is-owner="true"
            :can-recommend="false"
            :bridge-mode="isBridgeProfile"
            :bridge-rank="bridgeRank"
            :bridge-techniques="bridge.techniques"
            @edit="showCustomize = true"
            @recommendations-updated="loadRecommendations"
            @builder="builderOn = $event"
        >
          <!-- Части страницы для конструктора профиля -->
          <template #block="{ block }">
            <PlayerShowcase
                v-if="block.type === 'showcase'"
                :user="user"
                :rank="rank"
                is-me
                @link-minecraft="showCustomize = true"
            />
            <ClanBadge v-else-if="block.type === 'clan'" :clan-member="clanMember" />
            <RankBadge
                v-else-if="block.type === 'rank'"
                :position="isBridgeProfile ? bridge.rank.position : rank.position"
                :total="isBridgeProfile ? bridge.rank.total : rank.total"
            />
            <PlayerRatingBreakdown v-else-if="block.type === 'rating'" :rating="auth.rating" title-class="block-title" />
            <PlayerSeasons v-else-if="block.type === 'seasons'" :user-id="user.id" title-class="block-title" />
          </template>
        </PlayerCard>
      </section>

      <!-- Minecraft-витрина и факты одним рядом, как на странице игрока -->
      <div v-if="!builderOn && !Array.isArray(user.profile_blocks)" class="profile-row">
        <PlayerShowcase
            :user="user"
            :rank="rank"
            is-me
            @link-minecraft="showCustomize = true"
        />

        <aside class="profile-facts">
          <section class="fact">
            <h3 class="fact__title">Клан</h3>
            <ClanBadge :clan-member="clanMember" />
          </section>

          <section class="fact">
            <h3 class="fact__title">{{ isBridgeProfile ? 'Место в бридже' : 'Место в топе' }}</h3>
            <RankBadge
                :position="isBridgeProfile ? bridge.rank.position : rank.position"
                :total="isBridgeProfile ? bridge.rank.total : rank.total"
            />
          </section>

          <PlayerRatingBreakdown :rating="auth.rating" title-class="fact__title" />

          <PlayerSeasons :user-id="user.id" title-class="fact__title" />
        </aside>
      </div>

      <!--
        Виды бриджа. Стоят там же, где раньше была запись на тир-тест:
        в бридж-профиле это главный блок, в PvP — свёрнутый дополнительный.
      -->
      <section
          class="tests-section tests-section--bridge"
          :class="{
            'tests-section--collapsed': !bridgeOpen,
            'tests-section--demoted': !isBridgeProfile,
          }"
      >
        <div class="tests-section__ambient" />

        <header class="tests-section__header">
          <div>

            <h2>
              Виды бриджа
            </h2>

            <p>
              Подтверди вид роликом — тестер проверит и поставит оценку
            </p>
          </div>

          <div class="tests-section__actions">
            <button
                type="button"
                class="tests-section__button tests-section__button--bridge"
                @click="showBridgeForm = true"
            >
              <svg
                  viewBox="0 0 24 24"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2"
              >
                <path
                    d="M12 5v14M5 12h14"
                    stroke-linecap="round"
                />
              </svg>

              Подтвердить вид бриджа
            </button>

            <button
                type="button"
                class="tests-section__toggle"
                @click="bridgeOpen = !bridgeOpen"
            >
              {{ bridgeOpen ? 'Свернуть' : 'Развернуть' }}
            </button>
          </div>
        </header>

        <div class="tests-section__divider">
          <span />
          <i />
          <span />
        </div>

        <div v-show="bridgeOpen">
          <BridgeTechniqueHistory v-if="bridgeHistoryOpened || bridgeOpen" ref="bridgeHistory" />
        </div>
      </section>

      <!-- Тиры. В бридж-профиле свёрнуты: там главное — виды бриджа. -->
      <section
          class="tests-section"
          :class="{
            'tests-section--collapsed': !tierTestsOpen,
            'tests-section--demoted': isBridgeProfile,
          }"
      >
        <div class="tests-section__ambient" />

        <header class="tests-section__header">
          <div>

            <h2>
              Тир-тесты
            </h2>

            <p>
              Новый результат — новый шаг вверх
            </p>
          </div>

          <div class="tests-section__actions">
          <button
              type="button"
              class="tests-section__button"
              :class="{
                'tests-section__button--disabled': activeTest,
              }"
              @click="openTierTestForm"
          >
            <svg
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                stroke-width="2"
            >
              <path
                  d="M12 5v14M5 12h14"
                  stroke-linecap="round"
              />
            </svg>

            Новый тир-тест
          </button>

          <button
              type="button"
              class="tests-section__toggle"
              @click="tierTestsOpen = !tierTestsOpen"
          >
            {{ tierTestsOpen ? 'Свернуть' : 'Развернуть' }}
          </button>
          </div>
        </header>

        <div class="tests-section__divider">
          <span />
          <i />
          <span />
        </div>

        <div v-show="tierTestsOpen">
          <TierTestHistory />
        </div>
      </section>
      <footer class="profile-footer">
        <span />


        <span />
      </footer>

      <ProfileCustomizeModal
          v-if="showCustomize"
          @close="showCustomize = false"
          @updated="onCustomizeUpdated"
      />

      <TierTestForm
          v-model="showTierTestForm"
          :active-test="activeTest"
          @created="onTierTestCreated"
          @bridge-created="onBridgeCreated"
      />

      <BridgeTechniqueForm
          v-model="showBridgeForm"
          @created="onBridgeCreated"
      />

      <Teleport to="body">
        <div
            v-if="showActiveTestModal"
            class="active-test-modal-bg"
            @click.self="showActiveTestModal = false"
        >
          <div class="active-test-modal">
            <header class="active-test-modal__head">
              <h3>
                {{
                  activeTest?.status === 'in_progress'
                      ? 'Тест уже в работе'
                      : 'Заявка уже отправлена'
                }}
              </h3>

              <button
                  type="button"
                  class="active-test-modal__close"
                  aria-label="Закрыть"
                  @click="showActiveTestModal = false"
              >
                ×
              </button>
            </header>

            <div class="active-test-modal__body">
              <p>
                {{
                  activeTest?.status === 'in_progress'
                      ? 'Тестер уже взял твою заявку в работу. Дождись результата — отменить тест на этом этапе нельзя.'
                      : 'Заявка ждёт тестера. Вторую создавать не нужно — дождись этой или отмени её.'
                }}
              </p>

              <div
                  v-if="activeTest"
                  class="active-test-modal__meta"
              >
                <span>
                  {{
                    activeTest.mode === 'pvp'
                        ? 'PvP'
                        : 'BedWars'
                  }}
                </span>

                <span class="sep">
                  ·
                </span>

                <span>
                  {{
                    new Date(
                        activeTest.created_at,
                    ).toLocaleDateString('ru-RU')
                  }}
                </span>
              </div>

              <p
                  v-if="activeTestCancelError"
                  class="active-test-modal__error"
              >
                {{ activeTestCancelError }}
              </p>
            </div>

            <footer class="active-test-modal__foot">
              <button
                  type="button"
                  class="active-test-modal__close-btn"
                  @click="showActiveTestModal = false"
              >
                Понятно
              </button>

              <button
                  v-if="activeTest?.status === 'pending'"
                  type="button"
                  class="active-test-modal__cancel-btn"
                  :disabled="cancellingActive"
                  @click="cancelActiveTest"
              >
                {{
                  cancellingActive
                      ? 'Отмена…'
                      : 'Отменить заявку'
                }}
              </button>
            </footer>
          </div>
        </div>
      </Teleport>
    </template>

    <div
        v-else
        class="profile-loading"
    >
      <div class="profile-loading__orb">
        <span />
      </div>

      <span>
        Загрузка…
      </span>

      <small>
        Загрузка профиля
      </small>
    </div>

    <FeedList v-if="user" :user-id="user.id" heading="Мои публикации" />
    <MinecraftLinkModal
        v-if="linkNick"
        :nick="linkNick"
        @close="linkNick = null"
        @claimed="linkNick = null"
    />
  </main>
</template>

<style scoped>
@import "@/views/players/ProfileView.css";

.tests-section--demoted {
  opacity: .62;

  transition: opacity .2s ease;
}

.tests-section--demoted:hover {
  opacity: 1;
}

@media (prefers-reduced-motion: reduce) {
  .tests-section--demoted {
    transition: none;
  }
}
</style>