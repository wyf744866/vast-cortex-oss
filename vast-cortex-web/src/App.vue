<script setup lang="ts">
import SettingsModal from '@/components/SettingsModal.vue'
import { vastThemeOverrides } from '@/theme/naive'
import { NConfigProvider, NDialogProvider, NMessageProvider, NNotificationProvider, dateZhCN, zhCN } from 'naive-ui'
import { RouterView } from 'vue-router'
</script>

<template>
  <NConfigProvider :locale="zhCN" :date-locale="dateZhCN" :theme-overrides="vastThemeOverrides">
    <NMessageProvider>
      <NDialogProvider>
        <NNotificationProvider>
          <RouterView />
          <!-- 对话页不经 ConsoleLayout，系统设置弹窗需挂在全局 -->
          <SettingsModal />
        </NNotificationProvider>
      </NDialogProvider>
    </NMessageProvider>
  </NConfigProvider>
</template>
