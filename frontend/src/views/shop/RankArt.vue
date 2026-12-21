<script setup>
defineProps({rank:String})
const stars=Array.from({length:42},(_,i)=>({x:(i*97+21)%236,y:(i*i*17+11)%126,r:i%5===0?1.15:.6}))
</script>
<template>
<svg viewBox="0 0 240 160" aria-hidden="true" class="rank-art" :class="'art-'+rank">
  <image href="/images/home/misty-mountains-640.webp" width="240" height="160" preserveAspectRatio="xMidYMid slice" opacity=".53"/>
  <rect width="240" height="160" fill="currentColor" opacity=".13"/>
  <circle v-for="(s,i) in stars" :key="i" :cx="s.x" :cy="s.y" :r="s.r" fill="white" opacity=".55"/>
  <g fill="currentColor">
    <path d="M37 69h3v-4h3v4h4v3h-4v4h-3v-4h-3zM174 31h4v-5h3v5h5v3h-5v4h-3v-4h-4zM194 92h3v-3h2v3h3v2h-3v3h-2v-3h-3z"/>
    <path d="M66 23h3v3h-3zM54 109h4v4h-4zM153 115h3v3h-3z"/>
  </g>
  <g transform="translate(120 77)" stroke-linejoin="round">
    <ellipse cy="60" rx="45" ry="5" fill="#080813" opacity=".52"/>
    <ellipse cy="59" rx="24" ry="2" fill="currentColor" opacity=".42"/>
    <g v-if="rank==='vip'" transform="rotate(13)">
      <path d="M-32-31-13-48H15L32-31V25L11 46H-14L-32 28Z" fill="var(--deep)" stroke="#121525" stroke-width="7"/>
      <path d="M-32-31-13-48H15L32-31 13-21H-14Z" fill="var(--ice)"/>
      <path d="M-32-31-14-21V17L-32 28Z" fill="currentColor"/>
      <path d="M-14-21H13V17H-14Z" fill="var(--mid)"/>
      <path d="M-14-21H13L-14 10Z" fill="currentColor"/>
      <path d="M-32 28-14 17H13L11 46H-14Z" fill="var(--mid)"/>
      <path d="M-14 17 11 46H-14L-32 28Z" fill="currentColor"/>
      <path d="M13-21 32-31 13 17Z" fill="var(--mid)"/>
      <path d="M-27-30-10-44H6L-14-30ZM-9-17H1L-9-6Z" fill="white"/>
    </g>
    <g v-else-if="rank==='mvp'" transform="rotate(-10)">
      <path d="M-40-33 0-46 40-33V7L34 23 0 49-34 23-40 7Z" stroke="#111226" stroke-width="7" fill="var(--deep)"/>
      <path d="M-40-33 0-46 40-33 31-23 0-34-31-23V9L-25 20 0 40V49L-34 23-40 7Z" fill="var(--ice)"/>
      <path d="M0-34 31-23V9L25 20 0 40Z" fill="var(--mid)"/>
      <path d="M-31-23 0-34V40L-25 20-31 9Z" fill="#24528a"/>
      <path d="M-22-12-10-8 0 10 10-8 22-12 0 28Z" fill="currentColor"/>
      <path d="M-22-12-10-8 0 10V28Z" fill="white"/>
      <path d="M0-27 8-16 0-6-8-16Z" fill="var(--ice)"/>
    </g>
    <g v-else-if="rank==='mvp_plus'">
      <g v-for="side in [-1,1]" :key="side" :transform="'scale('+side+' 1)'">
        <path d="M20-12 78-31 70-12 56-6H67L56 8 41 13H52L39 26 18 27Z" fill="var(--mid)" stroke="#121529" stroke-width="6"/>
        <path d="M20-12 78-31 70-19 25-2ZM25 6 67-6 55 2 22 13ZM21 20 52 13 39 21 20 25Z" fill="var(--ice)"/>
      </g>
      <path d="M0-49 14-16 41-6 14 8 0 44-14 8-41-6-14-16Z" fill="currentColor" stroke="var(--deep)" stroke-width="5"/>
      <path d="M0-49V-5L-14-16ZM0-5 41-6 14 8ZM0-5-14 8-41-6Z" fill="white"/>
      <path d="M0-5 14 8 0 44Z" fill="var(--mid)"/>
    </g>
    <g v-else-if="rank==='apex'" transform="rotate(8)">
      <path d="M-49-25-24-9 0-44 24-9 49-25 37 29 0 42-37 29Z" fill="var(--mid)" stroke="#25162b" stroke-width="7"/>
      <path d="M-49-25-24-9 0-44V42L-37 29Z" fill="currentColor"/>
      <path d="M-49-25-24-9-30 3ZM-24-9 0-44-13-1ZM0-44 24-9 11-2ZM24-9 49-25 31 1Z" fill="var(--ice)"/>
      <path d="M-40 13 0 24 40 13 38 22 0 33-38 22Z" fill="var(--deep)"/>
      <path d="M0-16 14 3 0 22-14 3Z" fill="#a76bff" stroke="#fff1b7" stroke-width="4"/>
      <path d="M0-12V16L-10 3Z" fill="#6333a2"/>
      <path d="M-5-50H5V-40H-5ZM-55-33H-45V-23H-55ZM45-33H55V-23H45Z" fill="var(--ice)"/>
    </g>
    <g v-else>
      <g v-for="side in [-1,1]" :key="side" :transform="'scale('+side+' 1)'">
        <path d="M12-25 47-42 69-49 60-18 46-6 64-9 48 13 35 15 43 23 17 37Z" stroke="#170e27" stroke-width="7" fill="var(--deep)"/>
        <path d="M20-15 47-42 69-49 51-34 40-10ZM32 3 64-9 47 5 31 12Z" fill="currentColor"/>
        <path d="M0-26 20-33 37-14 26 20 0 46Z" fill="var(--mid)"/>
        <path d="M0-10 36-20 27-1 6 13 0 33Z" fill="#231639"/>
        <path d="M7 2 28-12 21 1 11 5Z" fill="white"/>
        <path d="M0 24 24 11 16 32 0 47Z" fill="var(--deep)"/>
        <path d="M0 30 17 20 10 31 0 35Z" fill="currentColor"/>
      </g>
      <path d="M0-52 15-23 0 5-15-23Z" fill="currentColor"/>
      <path d="M0-52V5L-15-23Z" fill="var(--ice)"/>
      <path d="M0-37 6-23 0-10-6-23Z" fill="white"/>
    </g>
  </g>
</svg>
</template>
<style scoped>
.rank-art{display:block;width:100%;background:#100f1c;color:var(--tone)}
.art-vip{--ice:#beffe7;--mid:#1aa984;--deep:#11555c}
.art-mvp{--ice:#b3f5ff;--mid:#177eac;--deep:#153764}
.art-mvp_plus{--ice:#d0dfff;--mid:#556ed7;--deep:#292459}
.art-apex{--ice:#fff1b8;--mid:#db762d;--deep:#913e31}
.art-legend{--ice:#f6cbff;--mid:#9847c5;--deep:#4f257c}
</style>
