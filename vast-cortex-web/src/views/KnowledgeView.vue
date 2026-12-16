<script setup lang="ts">
import { apiErrorMessage } from '@/api/http'
import { createCorpus, listCorpora } from '@/api/rag'
import CorpusFormDialog from '@/components/CorpusFormDialog.vue'
import CorpusListTable from '@/components/CorpusListTable.vue'
import DashboardPage from '@/components/DashboardPage.vue'
import DashboardPanel from '@/components/DashboardPanel.vue'
import RemoteKnowledgePanel from '@/components/RemoteKnowledgePanel.vue'
import { useAggregatePoll } from '@/composables/useAggregatePoll'
import { useSystemModels } from '@/composables/useSystemModels'
import {
  stopAllProgressPoll,
  syncProgressPollFromCorpora,
  useCorpusRebuild,
} from '@/composables/useCorpusRebuild'
import { useAuthStore } from '@/stores/auth'
import type { RagCorpusCreateBody, RagCorpusDetail } from '@/types/admin'
import { ragStatusLabel, ragStatusTagType } from '@/utils/ragStatus'
import { SYSTEM_EMBEDDING_ALIAS, SYSTEM_OCR_ALIAS } from '@/utils/systemModelLabels'
import { Plus } from '@vicons/tabler'
import { NAlert, NButton, NIcon, NTabPane, NTabs, NTag, useMessage } from 'naive-ui'
import { computed, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

/** 视口低于此宽度隐藏表格次要列 */
const KNOWLEDGE_COMPACT_TABLE_MEDIA = '(max-width: 1200px)'

type KnowledgeTabKey = 'builtin' | 'remote'

const message = useMessage()
const route = useRoute()
const router = useRouter()
const systemModels = useSystemModels()
const auth = useAuthStore()

const corpora = ref<RagCorpusDetail[]>([])
const loading = ref(false)
const createDialogShow = ref(false)
const isCompactTable = ref(false)
const remotePanelRef = ref<{ openCreate: () => void; reload: () => Promise<void> } | null>(null)

let compactMedia: MediaQueryList | null = null

const { aggregateStatus, refreshStatus } = useAggregatePoll()

const overallTagType = computed(() => ragStatusTagType(aggregateStatus.value?.status))

const activeTab = computed((): KnowledgeTabKey => {
  if (route.query.tab === 'builtin') {
    return 'builtin'
  }
  return 'remote'
})

const embeddingReady = computed(() => {
  if (!systemModels.settled.value) {
    return true
  }
  return systemModels.aliasPresent(SYSTEM_EMBEDDING_ALIAS)
})

const showEmbeddingHint = computed(() => {
  return activeTab.value === 'builtin' && systemModels.settled.value && !embeddingReady.value
})

const ocrReady = computed(() => {
  if (!systemModels.settled.value) {
    return true
  }
  return systemModels.aliasPresent(SYSTEM_OCR_ALIAS)
})

const showOcrHint = computed(() => {
  return activeTab.value === 'builtin' && systemModels.settled.value && !ocrReady.value
})

function updateCorpusInList(updated: RagCorpusDetail): void {
  const idx = corpora.value.findIndex((c) => c.key === updated.key)
  if (idx >= 0) {
    corpora.value[idx] = updated
  }
}

const { rebuildingKeys, requestRebuild } = useCorpusRebuild({
  onDetailUpdate: updateCorpusInList,
})

async function loadList(): Promise<void> {
  loading.value = true
  try {
    await refreshStatus()
    corpora.value = await listCorpora()
    syncProgressPollFromCorpora(corpora.value)
  } catch (err) {
    message.error(apiErrorMessage(err, '加载知识库失败'))
  } finally {
    loading.value = false
  }
}

function replaceTab(tab: KnowledgeTabKey): void {
  void router.replace({ query: { tab } })
}

function onTabUpdate(tab: string | number): void {
  if (tab === 'builtin') {
    replaceTab('builtin')
    return
  }
  replaceTab('remote')
}

function goModels(): void {
  void router.push({ name: 'models', query: { tab: 'system' } })
}

function redirectLegacyQueryKey(): void {
  const raw = route.query.key
  if (typeof raw !== 'string' || raw === '') {
    return
  }
  void router.replace({ name: 'knowledge-detail', params: { key: raw } })
}

function openDetail(key: string): void {
  if (key === '') {
    return
  }
  void router.push({ name: 'knowledge-detail', params: { key } })
}

async function onCreate(body: RagCorpusCreateBody): Promise<void> {
  try {
    const created = await createCorpus(body)
    message.success('场景库已创建')
    createDialogShow.value = false
    await loadList()
    openDetail(created.key)
  } catch (err) {
    message.error(apiErrorMessage(err, '创建失败'))
  }
}

async function onRebuild(key: string): Promise<void> {
  const row = corpora.value.find((c) => c.key === key) ?? null
  await requestRebuild(key, row, { pollProgress: true })
}

function onCompactMediaChange(): void {
  if (compactMedia != null) {
    isCompactTable.value = compactMedia.matches
  }
}

function onPrimaryAction(): void {
  if (activeTab.value === 'remote') {
    remotePanelRef.value?.openCreate()
    return
  }
  createDialogShow.value = true
}

async function onRefresh(): Promise<void> {
  if (activeTab.value === 'remote') {
    loading.value = true
    try {
      await remotePanelRef.value?.reload()
    } finally {
      loading.value = false
    }
    return
  }
  await loadList()
}

watch(
  () => route.query.tab,
  () => {
    if (activeTab.value === 'builtin' && corpora.value.length === 0 && !loading.value) {
      void loadList()
    }
  },
)

onMounted(() => {
  redirectLegacyQueryKey()
  compactMedia = window.matchMedia(KNOWLEDGE_COMPACT_TABLE_MEDIA)
  onCompactMediaChange()
  compactMedia.addEventListener('change', onCompactMediaChange)
  void systemModels.refresh()
  void loadList()
})

onUnmounted(() => {
  stopAllProgressPoll()
  if (compactMedia != null) {
    compactMedia.removeEventListener('change', onCompactMediaChange)
  }
})
</script>

<template>
  <DashboardPage
    title="知识库"
    description="管理内置文档库与外部知识来源，供 Agents/Chatbots 检索与问答。"
  >
    <template #actions>
      <div class="actions-row">
        <div v-if="activeTab === 'builtin' && aggregateStatus" class="overall-status">
          <span class="overall-label">整体状态</span>
          <NTag size="small" :type="overallTagType" :bordered="false">
            {{ ragStatusLabel(aggregateStatus.status) }}
          </NTag>
        </div>
        <NButton v-if="auth.isAdminOrAbove" type="primary" @click="onPrimaryAction">
          <template #icon><NIcon :component="Plus" /></template>
          {{ activeTab === 'remote' ? '新增外部来源' : '新建场景库' }}
        </NButton>
        <NButton secondary type="primary" :loading="loading" @click="onRefresh">刷新</NButton>
      </div>
    </template>

    <NTabs :value="activeTab" type="line" @update:value="onTabUpdate">
      <NTabPane name="remote" tab="外部来源">
        <RemoteKnowledgePanel ref="remotePanelRef" />
      </NTabPane>
      <NTabPane name="builtin" tab="内置知识库">
        <NAlert
          v-if="showEmbeddingHint"
          type="warning"
          title="未指定系统 Embedding"
          style="margin-bottom: 12px"
          :bordered="false"
        >
          内置知识库的索引构建与检索依赖系统 Embedding。请先在
          <button type="button" class="alert-link" @click="goModels">模型管理</button>
          中指定。
        </NAlert>
        <NAlert
          v-if="showOcrHint"
          type="info"
          title="未指定系统 OCR"
          style="margin-bottom: 12px"
          :bordered="false"
        >
          扫描版 PDF 与图片（jpg / jpeg / png / webp）解析需要系统 OCR；纯文本与带文字层的 PDF 不受影响。可在
          <button type="button" class="alert-link" @click="goModels">模型管理</button>
          中指定。
        </NAlert>
        <DashboardPanel title="场景库列表" :padded="false">
          <CorpusListTable
            :rows="corpora"
            :loading="loading"
            :rebuilding-keys="rebuildingKeys"
            selected-key=""
            :compact="isCompactTable"
            @open-detail="openDetail"
            @rebuild="onRebuild"
          />
        </DashboardPanel>
      </NTabPane>
    </NTabs>

    <CorpusFormDialog v-model:show="createDialogShow" @submit="onCreate" />
  </DashboardPage>
</template>

<style scoped>
.actions-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
}
.overall-status {
  display: inline-flex;
  align-items: center;
  gap: 8px;
  min-height: 34px;
  margin-right: 4px;
  padding-right: 12px;
  border-right: 1px solid #e6e8ec;
}
.overall-label {
  font-size: 13px;
  color: #8b909a;
  white-space: nowrap;
}
.alert-link {
  padding: 0;
  border: none;
  background: transparent;
  color: var(--vc-color-info, #2647b1);
  font: inherit;
  text-decoration: underline;
  cursor: pointer;
}
</style>
