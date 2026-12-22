<script setup>
import { computed } from 'vue'
const props=defineProps({ rating:{type:Object,required:true} })
const sources=computed(()=>[
  {label:'Тиры',points:props.rating.tiers_points,hint:`Среднее оценок: PvP ${props.rating.pvp}%, BedWars ${props.rating.bedwars}%, бридж ${props.rating.bridge}%`},
  {label:'Матчи',points:props.rating.match_points,hint:`Матчи турниров: ${props.rating.match_wins} побед`},
  {label:'Турниры',points:props.rating.tournament_points,hint:`Победы в турнирах: ${props.rating.tournament_wins}`},
  {label:'КВ',points:props.rating.war_points+props.rating.war_win_points,hint:`Клановые войны: ${props.rating.wars} участий, ${props.rating.wars_won} побед`},
])
</script>
<template>
  <span class="ranking-sources">
    <span class="ranking-sources__tiers"><span>PvP <b>{{ rating.pvp }}%</b></span><i>·</i><span>BW <b>{{ rating.bedwars }}%</b></span><i>·</i><span>Бридж <b>{{ rating.bridge }}%</b></span></span>
    <span class="ranking-sources__list" aria-label="Источники очков рейтинга">
      <span v-for="source in sources" :key="source.label" class="ranking-sources__item" :class="{'ranking-sources__item--earned':source.points>0}" :title="source.hint" :aria-label="`${source.hint}: +${source.points} очков`"><span>{{ source.label }}</span><b>+{{ source.points }}</b></span>
    </span>
  </span>
</template>
<style scoped>
.ranking-sources{display:flex;flex-direction:column;gap:7px;margin-top:3px;font-weight:400;line-height:1.35}
.ranking-sources__tiers{display:flex;flex-wrap:wrap;align-items:center;gap:5px;color:#aa9dbb;font-size:11px}.ranking-sources__tiers b{font-weight:500;color:#d1c5df}.ranking-sources__tiers i{font-style:normal;opacity:.45}
.ranking-sources__list{display:flex;flex-wrap:wrap;gap:5px}.ranking-sources__item{display:inline-flex;gap:6px;align-items:center;padding:3px 7px;border-radius:5px;background:#b7a0d308;color:#9c8eaf;font-size:11px;white-space:nowrap}.ranking-sources__item b{font-weight:600;color:#b0a1c0;font-variant-numeric:tabular-nums}.ranking-sources__item--earned{background:linear-gradient(110deg,#a67deb26,#76c7e510);color:#d7c1f3}.ranking-sources__item--earned b{color:#ece1ff}
@media(max-width:500px){.ranking-sources{gap:6px}.ranking-sources__tiers{gap:3px}.ranking-sources__item{padding:3px 5px;gap:4px}.ranking-sources__list{gap:4px}}
</style>
