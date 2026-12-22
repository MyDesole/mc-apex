<script setup>
import {computed,onBeforeUnmount,ref,toRaw,watch} from 'vue'
import {forumApi} from '@/services/forum/forum.js'
import AppIcon from '@/components/core/AppIcon.vue'
const props=defineProps({modelValue:{type:Array,default:()=>[]},max:{type:Number,default:5},disabled:Boolean})
const emit=defineEmits(['update:modelValue','state-change'])
const files=ref([...props.modelValue]),queue=ref([]),notice=ref(''),picker=ref(null)
const controllers=new Map(),signatures=new Map()
let alive=true,running=0,sequence=0,lastEmitted=null
const uploading=computed(()=>queue.value.some(f=>['queued','uploading'].includes(f.status)))
const hasErrors=computed(()=>queue.value.some(f=>f.status==='error'))
const total=computed(()=>files.value.length+queue.value.length)
watch(()=>[uploading.value,hasErrors.value,total.value],()=>emit('state-change',{uploading:uploading.value,errors:hasErrors.value,total:total.value}),{immediate:true})
function publish(){lastEmitted=[...files.value];emit('update:modelValue',lastEmitted)}
function dispose(entry){if(entry.preview)URL.revokeObjectURL(entry.preview)}
function clearQueue(){controllers.forEach(c=>c.abort());queue.value.forEach(dispose);queue.value=[];signatures.clear()}
watch(()=>props.modelValue,next=>{if(toRaw(next)===lastEmitted)return;clearQueue();files.value=[...next];notice.value=''})
const sizeLabel=size=>typeof size==='number'?(size>=1048576?(size/1048576).toFixed(1)+' МБ':Math.max(1,Math.round(size/1024))+' КБ'):size||''
function addFiles(picked){
 if(props.disabled||!alive)return
 notice.value=''
 let skipped=0,duplicates=0
 for(const file of Array.from(picked||[])){
  const signature=[file.name,file.size,file.lastModified].join(':')
  if(queue.value.some(f=>f.signature===signature)||[...signatures.values()].includes(signature)){duplicates++;continue}
  if(total.value>=props.max){skipped++;continue}
  const oversized=file.size>10*1024*1024
  queue.value.push({key:++sequence,file,signature,preview:file.type.startsWith('image/')?URL.createObjectURL(file):null,status:oversized?'error':'queued',error:oversized?'Файл больше 10 МБ. Уменьши его размер или убери из списка.':'',retryable:!oversized})
 }
 if(skipped)notice.value='Лимит — '+props.max+' файлов. Не добавлено: '+skipped+'.'
 else if(duplicates)notice.value='Этот файл уже добавлен.'
 pump()
}
function onPick(e){addFiles(e.target.files);e.target.value=''}
function pump(){if(!alive)return;while(running<2){const entry=queue.value.find(f=>f.status==='queued');if(!entry)break;upload(entry)}}
async function upload(entry){
 entry.status='uploading';entry.error='';running++
 const controller=new AbortController();controllers.set(entry.key,controller)
 try{
  const result=await forumApi.upload(entry.file,{signal:controller.signal})
  if(!alive||controller.signal.aborted||!queue.value.includes(entry))return
  if(!result?.attachment?.id)throw new Error('Сервер не подтвердил загрузку. Попробуй ещё раз.')
  const attachment=result.attachment
  files.value=[...files.value.filter(f=>f.id!==attachment.id),attachment]
  signatures.set(attachment.id,entry.signature)
  queue.value=queue.value.filter(f=>f!==entry);dispose(entry);publish()
 }catch(e){if(alive&&!controller.signal.aborted&&queue.value.includes(entry)){entry.status='error';entry.error=e.message||'Не удалось загрузить файл.'}}
 finally{controllers.delete(entry.key);running--;pump()}
}
function removeFile(file){if(props.disabled)return;files.value=files.value.filter(f=>f.id!==file.id);signatures.delete(file.id);publish();notice.value=''}
function removeEntry(entry){if(props.disabled)return;controllers.get(entry.key)?.abort();queue.value=queue.value.filter(f=>f!==entry);dispose(entry);notice.value='';pump()}
function retry(entry){if(props.disabled||!entry.retryable)return;entry.status='queued';entry.error='';pump()}
onBeforeUnmount(()=>{alive=false;clearQueue()})
defineExpose({addFiles,uploading,hasErrors})
</script>
<template>
 <div class="attach">
  <div class="attach__head"><button class="attach__pick" type="button" :disabled="disabled||total>=max" @click="picker?.click()"><AppIcon icon="doc" :size="16"/>Прикрепить файлы</button><input ref="picker" class="attach__input" type="file" multiple accept=".jpg,.jpeg,.png,.webp,.gif,.pdf,.txt,.md,.zip,.rar,.7z,.json,.log,.cfg,.yml,.yaml" :disabled="disabled||total>=max" aria-label="Выбрать файлы" @change="onPick"/><span class="attach__hint">{{total}} / {{max}} · до 10 МБ каждый</span></div>
  <p class="attach__help">Можно выбрать несколько сразу, перетащить сюда или вставить из буфера.</p>
  <p v-if="notice" class="attach__notice" role="status">{{notice}}</p>
  <div v-if="total" class="attach__list">
   <div v-for="file in files" :key="'ready-'+file.id" class="attach__item">
    <img v-if="file.is_image" :src="file.url" alt="" class="attach__thumb"/><AppIcon v-else icon="doc" :size="23" class="attach__file-icon"/>
    <div class="attach__meta"><a :href="file.url" target="_blank" rel="noopener" class="attach__name">{{file.name}}</a><span class="attach__status is-ready"><AppIcon icon="check" :size="11"/>Готово <i>· {{sizeLabel(file.size)}}</i></span></div>
    <button class="attach__remove" type="button" :disabled="disabled" :aria-label="'Убрать '+file.name" @click="removeFile(file)"><AppIcon icon="close" :size="15"/></button>
   </div>
   <div v-for="entry in queue" :key="entry.key" class="attach__item" :class="{'has-error':entry.status==='error','is-uploading':entry.status==='uploading'}">
    <img v-if="entry.preview" :src="entry.preview" alt="" class="attach__thumb"/><AppIcon v-else icon="doc" :size="23" class="attach__file-icon"/>
    <div class="attach__meta"><b class="attach__name">{{entry.file.name}}</b><span v-if="entry.status==='error'" class="attach__status is-error">{{entry.error}}</span><span v-else class="attach__status">{{entry.status==='uploading'?'Загружается…':'В очереди'}} · {{sizeLabel(entry.file.size)}}</span></div>
    <button v-if="entry.status==='error'&&entry.retryable" class="attach__retry" type="button" :disabled="disabled" :aria-label="'Повторить загрузку '+entry.file.name" @click="retry(entry)">Повторить</button>
    <button class="attach__remove" type="button" :disabled="disabled" :aria-label="'Убрать '+entry.file.name" @click="removeEntry(entry)"><AppIcon icon="close" :size="15"/></button>
   </div>
  </div>
  <p v-if="uploading" class="attach__summary" role="status">Загружаем файлы. Можно добавить ещё, пока есть свободные места.</p>
  <p v-else-if="hasErrors" class="attach__summary is-error" role="status">Повтори загрузку файлов с ошибкой или убери их перед отправкой.</p>
 </div>
</template>
<style scoped>@import './ForumAttachmentsInput.css';</style>
