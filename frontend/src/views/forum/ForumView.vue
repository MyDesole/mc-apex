<script setup>
import {computed,onMounted,onBeforeUnmount,ref,watch} from 'vue'
import {RouterLink,useRoute,useRouter} from 'vue-router'
import {forumApi} from '@/services/forum/forum.js'
import {useAuthStore} from '@/stores/core/auth.js'
import AppIcon from '@/components/core/AppIcon.vue'
import UserName from '@/components/players/UserName.vue'
const auth=useAuthStore(),route=useRoute(),router=useRouter()
const categories=ref([]),stats=ref({}),topics=ref([]),pagination=ref({current:1,last:1,total:0})
const loading=ref(true),metaLoading=ref(true),error=ref(''),metaError=ref(''),searchInput=ref(null)
const sorts=[{value:'activity',label:'Активные'},{value:'new',label:'Новые'},{value:'popular',label:'Популярные'},{value:'unanswered',label:'Без ответов'}]
const text=v=>typeof v==='string'?v:''
const filters=computed(()=>({category:text(route.query.category),search:text(route.query.q).trim().slice(0,120),sort:sorts.some(s=>s.value===route.query.sort)?route.query.sort:'activity',page:Math.min(100000,Math.max(1,parseInt(route.query.page)||1))}))
const search=ref(filters.value.search)
const activeCategory=computed(()=>categories.value.find(c=>c.slug===filters.value.category))
const hasFilters=computed(()=>!!(filters.value.category||filters.value.search||filters.value.sort!=='activity'))
const heading=computed(()=>filters.value.search?'Результаты поиска':activeCategory.value?.name||'Все обсуждения')
let request=0,alive=true,timer=null
function queryFor(change){const f={...filters.value,...change};return{...(f.category?{category:f.category}:{}),...(f.search?{q:f.search}:{}),...(f.sort!=='activity'?{sort:f.sort}:{}),...(f.page>1?{page:String(f.page)}:{})}}
function changeFilter(change,replace=false){clearTimeout(timer);return router[replace?'replace':'push']({name:'forum',query:queryFor({...((search.value.trim()!==filters.value.search)?{search:search.value.trim().slice(0,120),page:1}:{}),...change})})}
function applySearch(){changeFilter({search:search.value.trim().slice(0,120),page:1},true)}
function reset(){search.value='';changeFilter({category:'',search:'',sort:'activity',page:1})}
watch(search,()=>{clearTimeout(timer);if(search.value.trim()===filters.value.search)return;timer=setTimeout(applySearch,350)})
watch(()=>filters.value.search,value=>{if(search.value.trim()!==value)search.value=value})
async function loadTopics(){
 const token=++request;loading.value=true;error.value=''
 try{const data=await forumApi.topics({...filters.value,perPage:20});if(!alive||token!==request)return;topics.value=data.data??[];pagination.value={current:data.current_page??1,last:data.last_page??1,total:data.total??0}}
 catch(e){if(alive&&token===request)error.value=e.message||'Не удалось загрузить темы.'}
 finally{if(alive&&token===request)loading.value=false}
}
async function loadMeta(){metaLoading.value=true;metaError.value='';try{const data=await forumApi.index();if(!alive)return;categories.value=data.categories??[];stats.value=data.stats??{}}catch(e){if(alive)metaError.value='Не удалось загрузить разделы.'}finally{if(alive)metaLoading.value=false}}
watch(()=>JSON.stringify(filters.value),loadTopics,{immediate:true})
function startTopic(){router.push(auth.isAuthenticated?{name:'forum-new',query:filters.value.category?{category:filters.value.category}:{}}:{name:'login',query:{redirect:'/forum/new'+(filters.value.category?'?category='+encodeURIComponent(filters.value.category):'')}})}
function author(t){return typeof t.author==='object'&&t.author?t.author:{username:typeof t.author==='string'?t.author:t.author_username||t.user?.username||'Игрок'}}
function lastAuthor(t){return typeof t.last_reply_user==='string'?t.last_reply_user:t.last_reply_user?.username||author(t).username}
function excerpt(t){return String(t.body||'').replace(/<[^>]*>/g,' ').replace(/[#*_\[\]`]/g,'').replace(/\s+/g,' ').trim().slice(0,160)}
function when(value){if(!value)return'—';const date=new Date(value);if(!Number.isFinite(date.getTime()))return'—';const seconds=Math.max(0,(Date.now()-date)/1000);if(seconds<60)return'только что';if(seconds<3600)return Math.floor(seconds/60)+' мин назад';if(seconds<86400)return Math.floor(seconds/3600)+' ч назад';if(seconds<604800)return Math.floor(seconds/86400)+' дн назад';return date.toLocaleDateString('ru-RU',{day:'numeric',month:'short'})}
const count=n=>new Intl.NumberFormat('ru-RU',{notation:'compact',maximumFractionDigits:1}).format(Number(n)||0)
function goPage(page){changeFilter({page});searchInput.value?.scrollIntoView?.({block:'start',behavior:'instant'})}
onMounted(loadMeta)
onBeforeUnmount(()=>{alive=false;request++;clearTimeout(timer)})
</script>
<template>
 <main class="forum-page ff">
  <header class="ff-header"><div><span class="ff-eyebrow">СООБЩЕСТВО APEX</span><h1>Форум</h1><p>Вопросы, идеи и обсуждения проекта.</p></div><button class="ff-create" @click="startTopic"><svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" aria-hidden="true"><path d="M12 5v14M5 12h14"/></svg>Новая тема</button></header>
  <div class="ff-layout">
   <aside class="ff-sidebar" aria-label="Разделы форума">
    <h2>Разделы</h2>
    <div v-if="metaError" class="ff-side-error">{{metaError}} <button @click="loadMeta">Повторить</button></div>
    <nav class="ff-sections" aria-label="Категории">
     <button :class="{'is-active':!filters.category}" :aria-pressed="!filters.category" @click="changeFilter({category:'',page:1})"><AppIcon icon="chat" :size="17"/><span>Все обсуждения</span><small>{{metaLoading?'—':count(stats.topics)}}</small></button>
     <button v-for="category in categories" :key="category.id" :class="{'is-active':filters.category===category.slug}" :aria-pressed="filters.category===category.slug" :title="category.description" @click="changeFilter({category:category.slug,page:1})"><i :style="{background:category.color||'#a98ad9'}"/><span>{{category.name}}</span><small>{{category.topics_count??0}}</small></button>
    </nav>
    <div class="ff-summary"><span>Обсуждений <b>{{metaLoading?'—':count(stats.topics)}}</b></span><span>Ответов <b>{{metaLoading?'—':count(stats.replies)}}</b></span></div>
    <p class="ff-note">Нашёл ошибку или есть идея? Создай тему в подходящем разделе.</p>
   </aside>
   <section class="ff-discussions" aria-label="Обсуждения">
    <form class="ff-search" role="search" @submit.prevent="applySearch"><svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7" aria-hidden="true"><circle cx="10.5" cy="10.5" r="6.5"/><path d="m16 16 5 5"/></svg><input ref="searchInput" v-model="search" aria-label="Поиск по форуму" type="search" maxlength="120" placeholder="Поиск по названию и тексту темы" @keydown.esc.stop.prevent="search=''"/><button v-if="search" type="button" aria-label="Очистить поиск" @click="search=''"><AppIcon icon="close" :size="16"/></button><kbd v-else aria-hidden="true">Enter</kbd></form>
    <div class="ff-toolbar"><nav aria-label="Сортировка тем"><button v-for="sort in sorts" :key="sort.value" :class="{'is-active':filters.sort===sort.value}" :aria-pressed="filters.sort===sort.value" @click="changeFilter({sort:sort.value,page:1})">{{sort.label}}</button></nav><button v-if="hasFilters" class="ff-reset" @click="reset">Сбросить</button></div>
    <div class="ff-heading"><h2>{{heading}} <span v-if="!loading">{{count(pagination.total)}}</span></h2><span v-if="loading&&topics.length" role="status">Обновляем…</span><p v-if="activeCategory?.description">{{activeCategory.description}}</p></div>
    <div v-if="error" class="ff-error" role="alert"><p>{{error}}</p><button @click="loadTopics">Попробовать снова</button></div>
    <div v-else-if="loading&&!topics.length" class="ff-skeletons" role="status" aria-label="Загрузка обсуждений"><div v-for="n in 5" :key="n"><i/><span/></div></div>
    <div v-else-if="!topics.length" class="ff-empty"><AppIcon icon="chat" :size="32"/><h3>{{filters.search?'Ничего не найдено':'В этом разделе пока нет тем'}}</h3><p>{{filters.search?'Попробуй другой запрос или сбрось фильтры.':'Здесь можно задать вопрос или начать обсуждение.'}}</p><button v-if="hasFilters" @click="reset">Показать все обсуждения</button><button v-else @click="startTopic">Создать тему</button></div>
    <div v-else class="ff-topics" :class="{'is-loading':loading}" :aria-busy="loading">
     <article v-for="topic in topics" :key="topic.id" class="ff-topic" :class="{'is-pinned':topic.is_pinned}">
      <RouterLink class="ff-avatar" :to="{name:'forum-topic',params:{id:topic.id},query:route.query}" tabindex="-1" aria-hidden="true"><img v-if="topic.author_avatar||author(topic).avatar_url" :src="topic.author_avatar||author(topic).avatar_url" alt="" loading="lazy"/><span v-else>{{author(topic).username?.charAt(0)?.toUpperCase()||'И'}}</span></RouterLink>
      <div class="ff-topic-main"><div class="ff-topic-tags"><span class="ff-category"><i :style="{background:topic.category?.color||'#a98ad9'}"/>{{topic.category?.name||topic.category_name||'Обсуждение'}}</span><span v-if="topic.is_pinned" class="ff-pin"><AppIcon icon="star" :size="11"/>Закреплено</span><span v-if="topic.is_locked" class="ff-locked"><AppIcon icon="shield" :size="11"/>Закрыто</span></div><h3><RouterLink :to="{name:'forum-topic',params:{id:topic.id},query:route.query}">{{topic.title}}</RouterLink></h3><p v-if="excerpt(topic)" class="ff-excerpt">{{excerpt(topic)}}</p><div class="ff-byline"><UserName :user="author(topic)" compact/><span>·</span><time :datetime="topic.created_at" :title="topic.created_at?new Date(topic.created_at).toLocaleString('ru-RU'):''">{{when(topic.created_at)}}</time></div></div>
      <div class="ff-topic-numbers"><b>{{count(topic.replies_count??topic.replies)}}</b><span>ответов</span><small>{{count(topic.views)}} просмотров</small></div>
      <div class="ff-topic-last"><time :datetime="topic.last_reply_at||topic.created_at">{{when(topic.last_reply_at||topic.created_at)}}</time><span>{{(topic.replies_count??topic.replies??0)>0?lastAuthor(topic):'Пока без ответов'}}</span></div>
     </article>
    </div>
    <nav v-if="pagination.last>1&&!error" class="ff-pagination" aria-label="Страницы обсуждений"><button :disabled="pagination.current<=1||loading" @click="goPage(pagination.current-1)">← Назад</button><span>Страница <b>{{pagination.current}}</b> из {{pagination.last}}</span><button :disabled="pagination.current>=pagination.last||loading" @click="goPage(pagination.current+1)">Далее →</button></nav>
   </section>
  </div>
 </main>
</template>
<style scoped>@import './ForumView.css';</style>
