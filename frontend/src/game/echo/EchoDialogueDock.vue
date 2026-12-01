<script setup>
import EchoPortrait from './EchoPortrait.vue'

defineProps({ line:Object, index:Number, total:Number, portrait:String, busy:Boolean, label:String, error:String })
defineEmits(['next', 'back', 'close', 'expand'])
</script>

<template>
  <section class="echo-world-dialogue" role="dialog" aria-label="Разговор" @keydown.esc.stop.prevent="!busy && $emit('close')">
    <EchoPortrait v-if="line?.speaker !== 'Рассказчик'" :person="portrait || 'echo'" :size="56"/>
    <div class="conversation">
      <header><strong>{{ line?.speaker }}</strong><button type="button" aria-label="Закрыть разговор" :disabled="busy" @click="$emit('close')">×</button></header>
      <p aria-live="polite">{{ line?.text }}</p>
      <p v-if="error" role="alert">{{ error }}</p>
      <footer>
        <button type="button" class="conversation__expand" aria-label="Развернуть разговор" @click="$emit('expand')">Развернуть</button>
        <button v-if="index > 0" type="button" :disabled="busy" @click="$emit('back')">Назад</button>
        <button type="button" class="echo-primary" :disabled="busy" @click="$emit('next')">{{ busy ? 'Сохраняем…' : label }}</button>
      </footer>
    </div>
  </section>
</template>

<style scoped>
.echo-world-dialogue {
  position: fixed;
  z-index: 100;
  bottom: max(14px, env(safe-area-inset-bottom));
  left: 50%;
  translate: -50% 0;
  width: min(660px, calc(100% - 24px));
  max-height: min(56dvh, 360px);
  display: flex;
  gap: 12px;
  padding: 14px;
  overflow: auto;
  border: 1px solid #6b6956;
  border-radius: 6px;
  color: #e9e3d4;
  background: #202625;
  font: 14px/1.5 var(--font-body, sans-serif);
}
.conversation { flex: 1; min-width: 0; }
.conversation header,.conversation footer { display: flex; align-items: center; gap: 8px; }
.conversation header strong { flex: 1; color: #dfc087; }
.conversation p { margin: 8px 0 12px; }
.conversation footer { justify-content: flex-end; flex-wrap: wrap; }
.conversation button {
  min-height: 34px;
  font: inherit;
  font-size: 12px;
  padding: 5px 10px;
  color: inherit;
  background: transparent;
  border: 1px solid #51574f;
  border-radius: 4px;
  cursor: pointer;
}
.conversation button:focus-visible { outline: 2px solid #dfc087; outline-offset: 2px; }
.conversation .echo-primary { background: #dfc087; color: #242214; border-color: #dfc087; }
.conversation .conversation__expand { margin-right: auto; border-color: transparent; color: #b7b7a9; }
@media(max-width:550px) {
  .echo-world-dialogue { font-size:13px; gap:8px; padding:10px; }
  .echo-world-dialogue :deep(.echo-portrait-art) { width: 40px!important; height:40px!important; }
}
</style>
