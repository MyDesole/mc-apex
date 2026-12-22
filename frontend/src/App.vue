<script setup>
import LaunchAnnouncementsDialog from '@/components/core/LaunchAnnouncementsDialog.vue'
import { liteMode } from '@/composables/core/useLiteMode.js'
import AppLayout from '@/layouts/AppLayout.vue'
import DialogHost from '@/components/core/DialogHost.vue'
import ToastHost from '@/components/core/ToastHost.vue'
import MaintenanceOverlay from '@/components/core/MaintenanceOverlay.vue'
import WinterDecor from '@/components/core/WinterDecor.vue'
import TierTestFeedbackDialog from '@/components/tiers/TierTestFeedbackDialog.vue'
import FeedComposerDialog from '@/components/feed/FeedComposerDialog.vue'
import QuickActionsWidget from '@/components/core/QuickActionsWidget.vue'
</script>

<template>
  <AppLayout />
  <LaunchAnnouncementsDialog />

  <!-- Зимнее оформление: снег и ёлочки (с середины ноября по середину марта) -->
  <WinterDecor v-if="!liteMode" />

  <!-- Быстрые переходы и единственная плавающая точка входа в чат тестера. -->
  <QuickActionsWidget />
  <FeedComposerDialog />
  <TierTestFeedbackDialog />

  <!-- Окно «идёт обновление», пока API на деплое отвечает 503 -->
  <MaintenanceOverlay />

  <!-- Единое окно диалогов вместо встроенных alert/confirm/prompt -->
  <DialogHost />

  <!-- Всплывающие сообщения об ошибках и успехе -->
  <ToastHost />
</template>
