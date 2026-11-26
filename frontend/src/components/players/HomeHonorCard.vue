<script setup>
import { computed } from 'vue'
import { RouterLink } from 'vue-router'
import UserName from '@/components/players/UserName.vue'
import { userLink, clanLink } from '@/utils/links.js'
import { rankColor, rankLabel, rankShort } from '@/utils/playerStyling.js'
const props = defineProps({ entry: { type: Object, required: true }, position: { type: Number, required: true }, clan: Boolean })
const initial = computed(() => (props.clan ? props.entry.tag : props.entry.username)?.charAt(0).toUpperCase() || '?')
const accent = computed(() => {
  const color = props.clan ? props.entry.banner_color : rankColor(props.entry)
  return /^#[\da-f]{3,8}$/i.test(color || '') ? color : '#a88bff'
})
</script>
<template>
  <RouterLink :to="clan ? clanLink(entry) : userLink(entry)" class="honor-card" :class="{ 'honor-card--first': position === 1, 'honor-card--clan': clan }" :style="{ '--honor-color': ['#d5b87c', '#b9c3d1', '#c29477'][position - 1], '--card-accent': accent }">
    <div class="honor-card__banner" aria-hidden="true"><span class="honor-card__ordinal">{{ String(position).padStart(2, '0') }}</span><span class="honor-card__orbit" /></div>
    <div class="honor-card__top"><span class="honor-card__place">{{ position }} место</span><span v-if="clan" class="honor-card__banner-tag">{{ entry.tag }}</span></div>
    <div class="honor-card__identity">
      <div class="honor-card__avatar"><img v-if="entry.avatar_url" :src="entry.avatar_url" :alt="clan ? entry.name : entry.username" loading="lazy" decoding="async"><span v-else>{{ initial }}</span><span class="honor-card__medal" :aria-label="`${position} место`">{{ position }}</span></div>
      <div class="honor-card__name"><span v-if="clan" class="honor-card__tag">КЛАН / {{ entry.tag }}</span><h3><template v-if="clan">{{ entry.name }}</template><UserName v-else :user="entry" /></h3><span v-if="clan" class="honor-card__members">{{ entry.members_count ?? 0 }} участников</span><span v-else class="honor-card__tier" :title="rankLabel(entry)"><span :style="{ color: rankColor(entry) }">{{ rankShort(entry) }}</span> ранг игрока</span></div>
    </div>
    <div class="honor-card__bottom"><div class="honor-card__score"><strong>{{ clan ? (entry.power ?? 0) : (entry.rating_points ?? 0) }}</strong><span>{{ clan ? 'сила клана' : 'очков рейтинга' }}</span></div><span class="honor-card__visit" :aria-label="clan ? 'Открыть клан' : 'Открыть профиль'"><span>{{ clan ? 'В клан' : 'В профиль' }}</span><b aria-hidden="true">↗</b></span></div>
  </RouterLink>
</template>
<style scoped>
.honor-card{position:relative;display:flex;flex-direction:column;min-width:0;height:100%;min-height:225px;box-sizing:border-box;padding:22px;border:1px solid #c1c7dc26;border-top:2px solid var(--honor-color);border-radius:10px;background:linear-gradient(180deg,#20212bdb,#14151eed);color:#eceef6;text-decoration:none;transition:border-color .18s,background .18s}
.honor-card__banner,.honor-card__banner-tag,.honor-card__medal{display:none}
.honor-card__top{display:flex;align-items:center;min-height:18px;font-size:12px;font-weight:600;color:var(--honor-color);letter-spacing:.04em}
.honor-card__place{font-variant-numeric:tabular-nums}
.honor-card__identity{display:flex;align-items:center;gap:16px;min-width:0;margin:24px 0}
.honor-card__avatar{position:relative;display:grid;place-items:center;width:58px;height:58px;flex-shrink:0;box-sizing:border-box;padding:2px;border:1px solid #ccd1e233;border-radius:9px;background:#232532;font-size:25px;color:#dfe3ef;overflow:hidden}
.honor-card__avatar>img{display:block;width:100%;height:100%;min-width:0;min-height:0;object-fit:cover;border-radius:6px}
.honor-card__name{min-width:0;flex:1}.honor-card h3{font-family:var(--font-body);font-size:19px;line-height:1.35;font-weight:600;letter-spacing:-.02em;margin:0;overflow-wrap:anywhere}
.honor-card__tag{display:block;color:#969dad;font-size:11px;letter-spacing:.05em;margin-bottom:5px}.honor-card__tier,.honor-card__members{display:flex;align-items:center;gap:7px;font-size:12px;color:#a2a9b9;margin-top:6px}.honor-card__tier>span{font-size:13px;font-weight:650}
.honor-card__bottom{display:flex;justify-content:space-between;align-items:center;gap:12px;margin-top:auto;padding-top:17px;border-top:1px solid #c6cce21c}.honor-card__score{display:flex;align-items:baseline;gap:8px;flex-wrap:wrap}.honor-card__score strong{font-size:29px;font-weight:650;line-height:1;letter-spacing:-1px;color:#e9edf5;font-variant-numeric:tabular-nums}.honor-card__score>span{font-size:11px;color:#9ca4b5}.honor-card__visit{display:flex;align-items:center;gap:9px;font-size:11px;color:#a9afbf}.honor-card__visit b{font-size:17px;font-weight:400;color:#c4c9d6}.honor-card:focus-visible{outline:2px solid #b8a0de;outline-offset:4px}
@media(hover:hover){.honor-card:hover{border-color:#b7a0d566;border-top-color:var(--honor-color);background:linear-gradient(180deg,#282734ed,#181822f5)}}
@media(max-width:950px) and (min-width:701px){.honor-card{padding:17px}.honor-card__identity{gap:12px}.honor-card h3{font-size:17px}.honor-card__avatar{width:48px;height:48px}.honor-card__visit>span{display:none}}
@media(max-width:700px){.honor-card{min-height:0;padding:19px}.honor-card__identity{margin:20px 0;gap:14px}.honor-card__avatar{width:54px;height:54px}.honor-card h3{font-size:18px}.honor-card__score strong{font-size:27px}}
@media(prefers-reduced-motion:reduce){.honor-card{transition:none}}
</style>
