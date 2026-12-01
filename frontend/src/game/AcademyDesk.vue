<script setup>
import { computed, nextTick, ref, watch } from 'vue'
import { ELEMENTS } from '@/data/players/petArena.js'
import PetFigure from '@/components/pets/PetFigure.vue'
import PixelSprite from '@/components/shop/PixelSprite.vue'

const props = defineProps({
  roster: { type: Array, required: true },
  tree: Object,
  picked: Number,
  summary: { type: Array, required: true },
  busy: Boolean,
  loading: Boolean,
  error: String,
})
const emit = defineEmits(['pick', 'learn', 'respec'])
const query = ref('')
const branchKey = ref(null)
const talentKey = ref(null)
const inspection = ref(null)

const pets = computed(() => {
  const name = query.value.trim().toLocaleLowerCase('ru')
  return props.roster.filter(pet => pet.name.toLocaleLowerCase('ru').includes(name))
})
const branch = computed(() => props.tree?.branches.find(item => item.key === branchKey.value) ?? props.tree?.branches[0])
const talent = computed(() => branch.value?.talents.find(item => item.key === talentKey.value))
const tiers = computed(() => [...new Set(branch.value?.talents.map(item => item.tier))].sort((a, b) => a - b))
const element = computed(() => ELEMENTS[props.tree?.pet.element])
const gate = tier => (branch.value.gates ?? props.tree.gates)[tier] ?? 0

watch(() => props.picked, () => { talentKey.value = null })
watch(branch, () => {
  if (!talent.value) talentKey.value = branch.value?.talents.find(item => item.unlocked && item.rank < item.max)?.key ?? branch.value?.talents[0]?.key
})

const blocked = computed(() => {
  if (!talent.value) return ''
  if (talent.value.rank >= talent.value.max) return 'Изучен полностью'
  if (!talent.value.unlocked) return `Для этого яруса вложи ещё ${Math.max(0, gate(talent.value.tier) - branch.value.spent)} очков в эту ветку.`
  if (!props.tree.points.free) return 'Свободных очков нет. Они начисляются с уровнями питомца.'
  return ''
})

async function inspect(key) {
  talentKey.value = key
  await nextTick()
  if (matchMedia('(max-width: 760px)').matches) {
    inspection.value?.scrollIntoView({ block: 'nearest' })
    inspection.value?.focus({ preventScroll: true })
  }
}
</script>

<template>
  <div class="academy-desk">
    <aside v-if="roster.length" class="academy-roster" aria-label="Питомцы">
      <label>Питомцы<input v-model="query" type="search" placeholder="Поиск по имени" /></label>
      <ul>
        <li v-for="pet in pets" :key="pet.inventory_id">
          <button type="button" :aria-pressed="picked === pet.inventory_id" :disabled="busy" @click="emit('pick', pet.inventory_id)">
            <span class="academy-roster__portrait"><PetFigure :species="pet.species" :traits="pet.traits" :size="29" :backdrop="false" /></span>
            <span><b>{{ pet.name }}</b><small>{{ pet.level }} ур. · Свободно {{ pet.free }}</small></span>
          </button>
        </li>
      </ul>
      <p v-if="!pets.length">Питомцы не найдены.</p>
    </aside>

    <div v-if="tree" class="academy-work">
      <header class="academy-pet">
        <span class="academy-pet__stage"><PetFigure :species="tree.pet.species" :traits="tree.pet.traits" :size="53" :backdrop="false" /></span>
        <div><h2>{{ tree.pet.name }}</h2><p>{{ tree.pet.level }} ур. · <span :style="{ color: element?.color }">{{ element?.name }}</span></p></div>
        <div class="academy-pet__points" aria-live="polite"><b>{{ tree.points.free }}</b><span>Свободные очки</span><small>Вложено {{ tree.points.spent }} из {{ tree.points.total }}</small></div>
      </header>

      <nav class="academy-branches" aria-label="Ветки талантов">
        <button v-for="item in tree.branches" :key="item.key" type="button" :aria-pressed="branch?.key === item.key"
          :style="{ '--branch': item.color }" @click="branchKey = item.key">
          <PixelSprite :sprite="item.sprite" :size="22" />
          <span><b>{{ item.name }}</b><small>Вложено {{ item.spent }}</small></span>
        </button>
      </nav>

      <section v-if="branch" class="academy-study" :style="{ '--branch': branch.color }">
        <div class="academy-tiers">
          <h3>{{ branch.name }}</h3>
          <p>{{ branch.text }}</p>
          <section v-for="tier in tiers" :key="tier" class="academy-tier">
            <h4>Ярус {{ tier }} <small v-if="branch.spent < gate(tier)">От {{ gate(tier) }} очков в ветке</small></h4>
            <div class="academy-nodes">
              <button v-for="item in branch.talents.filter(node => node.tier === tier)" :key="item.key" type="button"
                :aria-pressed="item.key === talent?.key" :class="{ 'is-locked': !item.unlocked }" @click="inspect(item.key)">
                <PixelSprite :sprite="item.sprite" :size="25" />
                <span><b>{{ item.name }}</b><small>{{ item.unlocked ? `Ранг ${item.rank}/${item.max}` : 'Закрыт' }}</small></span>
              </button>
            </div>
          </section>
        </div>

        <aside v-if="talent" ref="inspection" class="academy-inspection" tabindex="-1" aria-label="Выбранный талант">
          <PixelSprite :sprite="talent.sprite" :size="44" />
          <h3>{{ talent.name }}</h3>
          <p class="academy-inspection__rank">Ранг {{ talent.rank }} из {{ talent.max }}</p>
          <p>{{ talent.text }}</p>
          <p v-if="blocked" class="academy-inspection__reason">{{ blocked }}</p>
          <button v-else type="button" class="academy-learn" :disabled="busy || loading" @click="emit('learn', branch, talent)">
            {{ talent.rank ? 'Повысить ранг' : 'Изучить' }} · 1 очко
          </button>
          <p v-if="error" role="alert" class="academy-inspection__error">{{ error }}</p>
          <button type="button" class="academy-back" @click="inspection?.parentElement?.querySelector('.academy-nodes button[aria-pressed=true]')?.focus()">К списку талантов</button>
        </aside>
      </section>

      <footer class="academy-footer">
        <details><summary>Активные бонусы</summary>
          <ul v-if="summary.length"><li v-for="item in summary" :key="item.key">{{ item.text }}</li></ul>
          <p v-else>Пока нет изученных талантов.</p>
        </details>
        <button type="button" :disabled="busy || loading || !tree.points.spent" @click="emit('respec')">
          Сбросить таланты · {{ tree.respec_cost.toLocaleString('ru-RU') }} ₳
        </button>
      </footer>
    </div>
    <p v-else-if="loading" role="status">Загружаем таланты…</p>
  </div>
</template>

<style scoped src="./AcademyDesk.css"></style>
