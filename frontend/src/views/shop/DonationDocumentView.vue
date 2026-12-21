<script setup>
import {ref,watch} from 'vue'
import {useRoute} from 'vue-router'
import {api} from '@/services/core/api.js'
const route=useRoute(),doc=ref(null),error=ref('')
watch(()=>route.params.slug,async slug=>{doc.value=null;error.value='';try{doc.value=await api.get(`/donate/documents/${encodeURIComponent(slug)}`)}catch{error.value='Документ пока не опубликован.'}},{immediate:true})
</script>
<template><main class="donate-page donate-legal-document"><RouterLink to="/">← На главную</RouterLink> · <RouterLink to="/donate">Магазин привилегий</RouterLink><template v-if="doc"><h1>{{doc.title}}</h1><p>Редакция {{doc.version}}</p><section v-for="(section,index) in doc.sections" :key="index"><h2>{{index+1}}. {{section.title}}</h2><p>{{section.text}}</p></section></template><p v-else>{{error||'Загрузка…'}}</p></main></template>
<style src="./DonateView.css"></style>
