<script setup>
defineProps({ selected: String })
const emit = defineEmits(['select'])

const editions = [
  { id: 'classic', name: 'Классика', description: 'Старая карта Деревни и Цитадели. Фермы, арена и подземелья без сюжетной кампании.' },
  { id: 'beta', name: 'Новый мир', description: 'Рисованные карты, интерьеры, разговоры с жителями и история Эхо.' },
]
</script>

<template>
  <div class="edition-options">
    <button v-for="edition in editions" :key="edition.id" type="button" class="edition-option"
      :aria-pressed="selected === edition.id" @click="emit('select', edition.id)">
      <span v-if="edition.id === 'beta'" class="edition-option__beta">Бета</span>
      <strong>{{ edition.name }}</strong>
      <span>{{ edition.description }}</span>
      <small v-if="selected === edition.id">Выбрано</small>
    </button>
  </div>
</template>

<style scoped>
.edition-options { display:grid; grid-template-columns:repeat(2,minmax(0,1fr)); gap:10px; }
.edition-option {
  position:relative; display:grid; align-content:start; gap:8px; min-height:130px;
  padding:15px; color:#ece6d5; background:#282f29; border:1px solid #525b4c;
  border-radius:6px; text-align:left; font:inherit; cursor:pointer;
}
.edition-option:hover, .edition-option[aria-pressed=true] { border-color:#dfc087; background:#33382c; }
.edition-option:focus-visible { outline:2px solid #dfc087; outline-offset:2px; }
.edition-option strong { font-size:17px; }
.edition-option > span:not(.edition-option__beta) { color:#cbc5b6; font-size:13px; line-height:1.55; }
.edition-option__beta, .edition-option small { width:max-content; color:#f3d9a1; font-size:11px; }
.edition-option__beta { padding:2px 6px; background:#4d402b; border:1px solid #77623e; border-radius:3px; }
@media(max-width:520px) { .edition-options { grid-template-columns:1fr; } .edition-option { min-height:0; } }
</style>
