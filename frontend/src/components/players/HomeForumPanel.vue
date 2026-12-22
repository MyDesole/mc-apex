<script setup>
import {onBeforeUnmount,onMounted,ref} from 'vue'
import {RouterLink} from 'vue-router'
import {forumApi} from '@/services/forum/forum.js'
const topics=ref([]),loading=ref(true),error=ref(false)
let alive=true,version=0
async function load(){
 const request=++version;loading.value=true;error.value=false
 try{const data=await forumApi.topics({sort:'activity',perPage:5});if(alive&&request===version)topics.value=(data.data??[]).slice(0,3)}
 catch{if(alive&&request===version)error.value=true}
 finally{if(alive&&request===version)loading.value=false}
}
function author(topic){return typeof topic.last_reply_user==='string'?topic.last_reply_user:topic.last_reply_user?.username||topic.author?.username||topic.author_username||'Игрок'}
function when(value){const date=new Date(value);if(!value||!Number.isFinite(date.getTime()))return'';const seconds=Math.max(0,(Date.now()-date)/1000);if(seconds<60)return'только что';if(seconds<3600)return Math.floor(seconds/60)+' мин назад';if(seconds<86400)return Math.floor(seconds/3600)+' ч назад';if(seconds<604800)return Math.floor(seconds/86400)+' дн назад';return date.toLocaleDateString('ru-RU',{day:'numeric',month:'short'})}
function replies(topic){const n=Number(topic.replies_count)||0;if(!n)return'Без ответов';const mod=n%100;return n+' '+(mod>=11&&mod<=14?'ответов':n%10===1?'ответ':n%10>=2&&n%10<=4?'ответа':'ответов')}
onMounted(load)
onBeforeUnmount(()=>{alive=false;version++})
</script>
<template>
 <section class="home-forum" aria-labelledby="home-forum-title">
  <header class="home-forum__head"><h2 id="home-forum-title">Обсуждают на форуме</h2><RouterLink to="/forum">Все обсуждения <span aria-hidden="true">↗</span></RouterLink></header>
  <div v-if="loading" class="home-forum__loading" role="status" aria-label="Загрузка обсуждений"><div v-for="n in 3" :key="n"><i/><span/></div></div>
  <div v-else-if="error" class="home-forum__state">Не удалось загрузить обсуждения. <button type="button" @click="load">Повторить</button></div>
  <div v-else-if="!topics.length" class="home-forum__state">Здесь появятся новые обсуждения. <RouterLink to="/forum/new">Создать тему →</RouterLink></div>
  <div v-else class="home-forum__topics">
   <RouterLink v-for="topic in topics" :key="topic.id" :to="{name:'forum-topic',params:{id:topic.id}}" class="home-forum__topic">
    <span class="home-forum__icon" aria-hidden="true"><svg width="19" height="19" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.5"><path d="M20 4H4v13h5l4 4v-4h7V4Z"/><path d="M8 8h8M8 12h5"/></svg></span>
    <div class="home-forum__main"><span class="home-forum__category"><i :style="{background:topic.category?.color||'#ad8fd6'}"/>{{topic.category?.name||topic.category_name||'Форум'}}</span><h3>{{topic.title}}</h3><span class="home-forum__activity">{{author(topic)}} <i>·</i> <time :datetime="topic.last_reply_at||topic.created_at">{{when(topic.last_reply_at||topic.created_at)}}</time></span></div>
    <span class="home-forum__replies" :class="{'is-empty':!topic.replies_count}">{{replies(topic)}}</span><span class="home-forum__arrow" aria-hidden="true">↗</span>
   </RouterLink>
  </div>
 </section>
</template>
<style scoped>@import './HomeForumPanel.css';</style>
