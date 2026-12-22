<script setup>
import { computed, KeepAlive, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue'
import FeedPostCard from './FeedPostCard.vue'
const props = defineProps({ posts: {type:Array,required:true}, hasMore:Boolean, loading:Boolean })
const emit = defineEmits(['more','removed'])
const root = ref(null), sentinel = ref(null), scroll = ref(0), viewport = ref(900), origin = ref(0), heights = reactive(new Map())
const ESTIMATE = 400, OVERSCAN = 1200, GAP = 20
const elements = new Map(), measuredIds = new WeakMap()
let resize, intersection, frame, mounted = false
const layout = computed(() => {
  let offset = 0
  return props.posts.map(post => {const height = heights.get(post.id) ?? ESTIMATE; const row = {post, start:offset, height}; offset += height+GAP; return row})
})
const visible = computed(() => {
  const top = scroll.value-origin.value-OVERSCAN, bottom = scroll.value-origin.value+viewport.value+OVERSCAN
  return new Set(layout.value.filter(row => row.start+row.height>=top && row.start<=bottom).map(row=>row.post.id))
})
function measurePosition() {
  frame = null
  if (!mounted || !root.value) return
  scroll.value=window.scrollY; viewport.value=window.innerHeight; origin.value=root.value.getBoundingClientRect().top+window.scrollY
  const bounds = sentinel.value?.getBoundingClientRect()
  if (bounds && bounds.top < window.innerHeight+800 && bounds.bottom>=0 && props.hasMore && !props.loading) emit('more')
}
function schedule() {if (!frame) frame=requestAnimationFrame(measurePosition)}
function bindRow(id, element) {
  const previous=elements.get(id)
  if (previous===element) return
  if (previous) resize?.unobserve(previous)
  if (!element) {elements.delete(id);return}
  elements.set(id,element); measuredIds.set(element,id); resize?.observe(element)
}
watch(() => [props.posts.length,props.loading,props.hasMore], async () => {await nextTick();schedule()})
onMounted(() => {
  mounted=true
  if (typeof ResizeObserver !== 'undefined') {
    resize=new ResizeObserver(entries=>{
      for(const entry of entries){const id=measuredIds.get(entry.target);if(visible.value.has(id)){const height=entry.target.getBoundingClientRect().height;if(height>0 && Math.abs((heights.get(id)??ESTIMATE)-height)>1)heights.set(id,height)}}
      schedule()
    })
    for (const element of elements.values()) resize.observe(element)
  }
  if (typeof IntersectionObserver !== 'undefined') {
    intersection=new IntersectionObserver(entries=>{if(entries.some(e=>e.isIntersecting) && props.hasMore && !props.loading)emit('more')},{rootMargin:'800px'})
    if(sentinel.value)intersection.observe(sentinel.value)
  }
  window.addEventListener('scroll',schedule,{passive:true});window.addEventListener('resize',schedule);measurePosition()
})
onUnmounted(()=>{mounted=false;cancelAnimationFrame(frame);resize?.disconnect();intersection?.disconnect();window.removeEventListener('scroll',schedule);window.removeEventListener('resize',schedule)})
</script>
<template>
  <div ref="root" class="feed-virtual-list">
    <div v-for="row in layout" :key="row.post.id" :ref="element=>bindRow(row.post.id,element)" class="feed-virtual-list__row" :style="visible.has(row.post.id)?null:{height:row.height+'px'}">
      <KeepAlive><FeedPostCard v-if="visible.has(row.post.id)" :key="row.post.id" :post="row.post" managed @removed="emit('removed',$event)"/></KeepAlive>
    </div>
    <div ref="sentinel" class="feed-virtual-list__sentinel" :aria-busy="loading"><span v-if="loading && posts.length" role="status">Загружаем публикации…</span></div>
  </div>
</template>
<style scoped>
.feed-virtual-list{min-width:0;overflow-anchor:auto}.feed-virtual-list__row{min-width:0;margin-bottom:20px;display:flow-root}.feed-virtual-list__sentinel{min-height:1px;text-align:center;color:#a79aaf;font-size:12px;padding:1px 0}.feed-virtual-list__sentinel[aria-busy=true]{padding:16px 0}
</style>
