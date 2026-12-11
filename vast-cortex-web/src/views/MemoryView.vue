<script setup lang="ts">
import { listMemory } from '@/api/memory'
import DashboardPage from '@/components/DashboardPage.vue'
import DashboardPanel from '@/components/DashboardPanel.vue'
import { NEmpty, useMessage } from 'naive-ui'
import { onMounted, ref } from 'vue'

const message = useMessage()
const items = ref<unknown[]>([])
const loading = ref(false)

async function load(): Promise<void> {
  loading.value = true
  try {
    items.value = await listMemory()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '加载 Memory 失败')
  } finally {
    loading.value = false
  }
}

onMounted(() => {
  void load()
})
</script>

<template>
  <DashboardPage
    title="Memory"
    description="管理 Agents/Chatbots 的长期记忆（当前版本为占位）。"
  >
    <DashboardPanel title="条目">
      <NEmpty v-if="!loading && items.length === 0" description="暂无 Memory 条目（占位）" />
    </DashboardPanel>
  </DashboardPage>
</template>
