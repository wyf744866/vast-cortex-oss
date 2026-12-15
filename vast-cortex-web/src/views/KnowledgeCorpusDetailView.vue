<script setup lang="ts">
import { apiErrorMessage } from '@/api/http'
import {
  deleteCorpus,
  getCorpus,
  listParserExtensions,
} from '@/api/rag'
import CorpusDetailPanel from '@/components/CorpusDetailPanel.vue'
import DashboardPage from '@/components/DashboardPage.vue'
import DashboardPanel from '@/components/DashboardPanel.vue'
import {
  stopAllProgressPoll,
  stopProgressPollKey,
  syncDocumentActivityPoll,
  useCorpusRebuild,
} from '@/composables/useCorpusRebuild'
import type { RagCorpusDetail } from '@/types/admin'
import { NButton, useMessage } from 'naive-ui'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const message = useMessage()
const route = useRoute()
const router = useRouter()

const detail = ref<RagCorpusDetail | null>(null)
const detailLoading = ref(false)
const parserExtensions = ref<string[]>([])

const corpusKey = computed(() => {
  const raw = route.params.key
  if (typeof raw === 'string') {
    return raw
  }
  return ''
})

const pageTitle = computed(() => {
  if (detail.value != null && detail.value.displayName !== '') {
    return detail.value.displayName
  }
  if (corpusKey.value !== '') {
    return corpusKey.value
  }
  return '场景库详情'
})

const pageDescription = computed(() => {
  if (corpusKey.value === '') {
    return ''
  }
  return `维护「${corpusKey.value}」知识库的语料与检索索引。`
})

function updateDetailIfCurrent(updated: RagCorpusDetail): void {
  if (updated.key === corpusKey.value) {
    detail.value = updated
  }
}

const { isRebuilding, requestRebuild, ensureProgressPoll, ensureDocumentActivityPoll } = useCorpusRebuild({
  onDetailUpdate: updateDetailIfCurrent,
})

function onDocumentActivity(): void {
  if (corpusKey.value === '') {
    return
  }
  ensureDocumentActivityPoll(corpusKey.value)
}

const rebuilding = computed(() => isRebuilding(corpusKey.value))

async function loadParsers(): Promise<void> {
  try {
    const res = await listParserExtensions()
    parserExtensions.value = res.extensions ?? []
  } catch {
    parserExtensions.value = []
  }
}

async function loadDetail(key: string): Promise<void> {
  if (key === '') {
    detail.value = null
    return
  }
  detailLoading.value = true
  try {
    detail.value = await getCorpus(key)
    if (detail.value != null && detail.value.index != null && detail.value.index.status === 'BUILDING') {
      ensureProgressPoll(key, detail.value.index.status)
    }
    syncDocumentActivityPoll(detail.value)
  } catch (err) {
    detail.value = null
    message.error(apiErrorMessage(err, '加载语料库详情失败'))
  } finally {
    detailLoading.value = false
  }
}

async function refreshDetail(): Promise<void> {
  if (corpusKey.value === '') {
    return
  }
  await loadDetail(corpusKey.value)
}

function backToList(): void {
  void router.push({ name: 'knowledge', query: { tab: 'builtin' } })
}

async function onRebuild(): Promise<void> {
  await requestRebuild(corpusKey.value, detail.value, { pollProgress: true })
}

async function onDelete(): Promise<void> {
  const key = corpusKey.value
  if (key === '') {
    return
  }
  try {
    await deleteCorpus(key)
    message.success('已删除')
    backToList()
  } catch (err) {
    message.error(apiErrorMessage(err, '删除失败'))
  }
}

watch(
  corpusKey,
  (key, prevKey) => {
    if (prevKey !== undefined && prevKey !== '' && prevKey !== key) {
      stopProgressPollKey(prevKey)
    }
    if (key === '') {
      detail.value = null
      return
    }
    void loadDetail(key)
  },
  { immediate: true },
)

onMounted(() => {
  void loadParsers()
})

onUnmounted(() => {
  stopAllProgressPoll()
})
</script>

<template>
  <DashboardPage :title="pageTitle" :description="pageDescription">
    <template #actions>
      <div class="actions-row">
        <NButton secondary @click="backToList">返回列表</NButton>
        <NButton secondary type="primary" :loading="detailLoading" @click="refreshDetail">刷新</NButton>
      </div>
    </template>

    <DashboardPanel :padded="false">
      <CorpusDetailPanel
        :corpus-key="corpusKey"
        :detail="detail"
        :detail-loading="detailLoading"
        :parser-extensions="parserExtensions"
        :rebuilding="rebuilding"
        @close="backToList"
        @refresh="refreshDetail"
        @rebuild="onRebuild"
        @delete="onDelete"
        @document-activity="onDocumentActivity"
      />
    </DashboardPanel>
  </DashboardPage>
</template>

<style scoped>
.actions-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}
</style>
