<script setup>
import ServerAddress from '@/components/core/ServerAddress.vue'

defineProps({
  address: { type: String, required: true },
})
</script>

<template>
  <div class="server-addresses">
    <div class="server-addresses__entry">
      <span>Основной вход</span>
      <ServerAddress :address="address" />
    </div>
    <div class="server-addresses__entry">
      <span>Запасной вход через Европу</span>
      <ServerAddress address="eu.apexpvp.pro" />
    </div>
  </div>
</template>

<style scoped src="./ServerAddresses.css"></style>
