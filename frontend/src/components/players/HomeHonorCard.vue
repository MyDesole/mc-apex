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
  <RouterLink :to="clan ? clanLink(entry) : userLink(entry)" class="honor-card" :class="{ 'honor-card--first': position === 1, 'honor-card--clan': clan }" :style="{ '--honor-color': ['#ffe1a0', '#9beaff', '#f7b9dd'][position - 1], '--card-accent': accent }">
    <div class="honor-card__banner" aria-hidden="true"><span class="honor-card__ordinal">{{ String(position).padStart(2, '0') }}</span><span class="honor-card__orbit" /></div>
    <div class="honor-card__top"><span class="honor-card__place">{{ position === 1 ? '✦ Лидер рейтинга' : `${position} место` }}</span><span v-if="clan" class="honor-card__banner-tag">{{ entry.tag }}</span></div>
    <div class="honor-card__identity">
      <div class="honor-card__avatar"><img v-if="entry.avatar_url" :src="entry.avatar_url" :alt="clan ? entry.name : entry.username" loading="lazy" decoding="async"><span v-else>{{ initial }}</span><span class="honor-card__medal" :aria-label="`${position} место`">{{ position }}</span></div>
      <div class="honor-card__name"><span v-if="clan" class="honor-card__tag">КЛАН / {{ entry.tag }}</span><h3><template v-if="clan">{{ entry.name }}</template><UserName v-else :user="entry" /></h3><span v-if="clan" class="honor-card__members">{{ entry.members_count ?? 0 }} участников</span><span v-else class="honor-card__tier" :title="rankLabel(entry)"><span :style="{ color: rankColor(entry) }">{{ rankShort(entry) }}</span> ранг игрока</span></div>
    </div>
    <div class="honor-card__bottom"><div class="honor-card__score"><strong>{{ clan ? (entry.power ?? 0) : (entry.rating_points ?? 0) }}</strong><span>{{ clan ? 'сила клана' : 'очков рейтинга' }}</span></div><span class="honor-card__visit" :aria-label="clan ? 'Открыть клан' : 'Открыть профиль'"><span>{{ clan ? 'В клан' : 'В профиль' }}</span><b aria-hidden="true">↗</b></span></div>
  </RouterLink>
</template>
<style scoped>
.honor-card{--card-accent:#a88bff;position:relative;isolation:isolate;display:flex;flex-direction:column;min-width:0;height:100%;padding:20px;border:1px solid #b7a2ff55;border-radius:16px;background:#171322;color:#f9f5ff;text-decoration:none;overflow:hidden;box-shadow:0 12px 30px #08050f40;transition:transform .22s,border-color .22s,box-shadow .22s}
.honor-card:after{content:'';position:absolute;z-index:-1;inset:0;border-radius:inherit;pointer-events:none;background:radial-gradient(ellipse at 0 100%,color-mix(in srgb,var(--card-accent) 14%,transparent),transparent 65%)}
.honor-card--first{border-color:#f8d48a9c;box-shadow:0 0 0 1px #ffe4a511,0 10px 45px #be83ff1c}.honor-card--first:after{background:radial-gradient(ellipse at 0 100%,#b196ff22,transparent 65%)}
.honor-card__banner{position:absolute;z-index:-1;inset:0 0 auto;height:153px;overflow:hidden;background:linear-gradient(0deg,#171322,transparent 70%),linear-gradient(110deg,#943ef68c,#1597d6a6),url('/images/home/misty-mountains-640.webp') center 45%/cover;filter:saturate(1.25)}
.honor-card--first .honor-card__banner{height:180px;background:linear-gradient(0deg,#171322,transparent 85%),linear-gradient(115deg,#d797456e,#a249d2a0 50%,#009ed099),url('/images/home/misty-mountains-640.webp') center 35%/cover}
.honor-card--clan .honor-card__banner{background:linear-gradient(0deg,#171322,transparent 80%),linear-gradient(120deg,color-mix(in srgb,var(--card-accent) 58%,#963dec),#147baa99),url('/images/home/misty-mountains-640.webp') center/cover}
.honor-card__ordinal{position:absolute;right:10px;top:32px;font-size:110px;line-height:1;letter-spacing:-9px;font-weight:800;color:#f1eaff26;font-family:var(--font-body);transform:skewY(-7deg)}
.honor-card--first .honor-card__ordinal{color:#ffe2a938;font-size:125px;top:38px}
.honor-card__orbit{position:absolute;width:220px;height:220px;right:-90px;top:-120px;border:1px solid #e8ddff45;border-radius:50%;box-shadow:0 0 0 25px #dcc5ff08,0 0 0 50px #dcc5ff06;transform:rotate(-25deg)}
.honor-card__top{display:flex;justify-content:space-between;align-items:center;gap:10px;min-height:25px;color:var(--honor-color);font-size:10px;font-weight:600;letter-spacing:.06em;text-transform:uppercase}
.honor-card__place{padding:5px 9px;border-radius:5px;background:#100c2475;border:1px solid #e2ccff26;color:#eee3ff;backdrop-filter:blur(6px)}.honor-card--first .honor-card__place{color:#ffe6af;background:#49352385;border-color:#ffe2ac4a}.honor-card__banner-tag{font-size:11px;letter-spacing:.12em;color:#eee4ff}
.honor-card__identity{display:flex;flex-direction:column;align-items:flex-start;min-width:0;margin:46px 0 21px;gap:16px}.honor-card--first .honor-card__identity{margin-top:57px}
.honor-card__avatar{position:relative;width:78px;height:78px;flex-shrink:0;padding:4px;border-radius:19px;background:linear-gradient(140deg,#a78bfa,#66d5f8);display:grid;place-items:center;font-size:30px;color:#f7f0ff;box-shadow:0 8px 24px #05031166;transform:rotate(-4deg)}
.honor-card__avatar:before{content:'';position:absolute;inset:4px;border-radius:15px;z-index:-1;background:#282039}.honor-card__avatar>img{width:100%;height:100%;min-height:0;object-fit:cover;border-radius:15px}.honor-card--first .honor-card__avatar{width:87px;height:87px;background:linear-gradient(140deg,#ffe7a9,#ebbd68 45%,#a88bff);box-shadow:0 8px 24px #05031166,0 0 28px #ecc38222}
.honor-card__medal{position:absolute;bottom:-7px;right:-7px;width:25px;height:25px;border:2px solid #191322;border-radius:8px;background:var(--honor-color);color:#302033;display:grid;place-items:center;font-size:12px;font-weight:800;transform:rotate(4deg)}
.honor-card__name{width:100%;min-width:0}.honor-card h3{font-family:var(--font-body);font-size:21px;line-height:1.4;font-weight:650;letter-spacing:-.025em;margin:0;overflow-wrap:anywhere}.honor-card__tag{display:block;color:#c7b8e5;font-size:10px;letter-spacing:.15em;margin-bottom:4px}.honor-card__tier,.honor-card__members{display:flex;gap:8px;align-items:center;margin-top:8px;font-size:11px;color:#c4b7d6}.honor-card__tier>span{font-weight:750;font-size:15px}
.honor-card__bottom{display:flex;align-items:center;justify-content:space-between;gap:12px;margin-top:auto;padding-top:17px;border-top:1px solid #dac9f526}.honor-card__score{display:flex;align-items:baseline;gap:9px;flex-wrap:wrap}.honor-card__score strong{font-size:36px;line-height:1;letter-spacing:-1.5px;color:var(--honor-color);font-weight:750}.honor-card__score>span{font-size:10px;color:#c6b8d8;max-width:57px;line-height:1.4}.honor-card__visit{display:flex;align-items:center;gap:9px;font-size:10px;color:#d4c6e9}.honor-card__visit b{display:grid;place-items:center;width:31px;height:31px;border-radius:9px;border:1px solid #dbc6ff50;background:#c8a2ff1c;color:#f0e4ff;font-size:17px;font-weight:400;transition:background .2s}.honor-card--first .honor-card__visit b{border-color:#ffe0a35c;background:#e9c58022;color:#ffe6ad}.honor-card:focus-visible{outline:2px solid #d4b4ff;outline-offset:4px}
@media(hover:hover){.honor-card:hover{border-color:#c6a6ff;transform:translateY(-5px);box-shadow:0 18px 45px #6224b433}.honor-card--first:hover{border-color:#ffe4ad;box-shadow:0 18px 45px #cda25e22}.honor-card:hover .honor-card__visit b{background:#be91ff40}}
@media(max-width:950px) and (min-width:701px){.honor-card{padding:17px}.honor-card__visit>span{display:none}.honor-card h3{font-size:18px}.honor-card__score strong{font-size:32px}}
@media(max-width:700px){.honor-card{padding:19px}.honor-card__banner,.honor-card--first .honor-card__banner{height:150px}.honor-card__identity,.honor-card--first .honor-card__identity{flex-direction:row;gap:16px;align-items:center;margin:34px 0 24px}.honor-card__avatar,.honor-card--first .honor-card__avatar{width:72px;height:72px;border-radius:17px}.honor-card__avatar>img{border-radius:13px}.honor-card h3{font-size:20px}.honor-card__name{flex:1}.honor-card__ordinal,.honor-card--first .honor-card__ordinal{font-size:110px;top:24px;right:7px;color:#f6e8ff18}.honor-card__bottom{padding-top:15px}.honor-card__score strong{font-size:33px}.honor-card__score>span{max-width:none;font-size:11px}}
@media(prefers-reduced-motion:reduce){.honor-card,.honor-card__visit b{transition:none}.honor-card:hover{transform:none}}
</style>
