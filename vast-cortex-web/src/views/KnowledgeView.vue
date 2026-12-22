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
import { copyTextSync } from '@/utils/copyText'
import { Plus, Terminal2 } from '@vicons/tabler'
import {
  NAlert,
  NButton,
  NIcon,
  NModal,
  NTabPane,
  NTabs,
  NTag,
  useMessage,
} from 'naive-ui'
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

const apiUsageOpen = ref(false)

/**
 * 业务面 URL Base：生产态控制台与 API 同源；开发态页面在 Vite 5173，
 * API 经代理转发到后端 18085，与后端 PublicApiBaseResolver 一样改用 18085。
 */
const publicApiBase = computed(() => {
  const { protocol, hostname, port } = window.location
  if (import.meta.env.DEV && port === '5173') {
    return protocol + '//' + hostname + ':18085/api/v1'
  }
  return window.location.origin + '/api/v1'
})

/** 业务面主机（不含 /api/v1），与 Agent API 文档的 Base URL 口径一致 */
const publicApiOrigin = computed(() => publicApiBase.value.replace(/\/api\/v1$/, ''))

const PUBLIC_RAG_ENDPOINTS = [
  { method: 'GET', path: '/api/v1/public/rag/corpora', desc: '列出可检索语料' },
  { method: 'POST', path: '/api/v1/public/rag/search', desc: '检索单个语料' },
] as const

const KEY_PLACEHOLDER = 'vc_YOUR_API_KEY'

const corporaCurl = computed(() => {
  return 'curl -s "' + publicApiBase.value + '/public/rag/corpora" \\\n' +
    '  -H "Authorization: Bearer ' + KEY_PLACEHOLDER + '"'
})

const searchCurl = computed(() => {
  return 'curl -s -X POST "' + publicApiBase.value + '/public/rag/search" \\\n' +
    '  -H "Authorization: Bearer ' + KEY_PLACEHOLDER + '" \\\n' +
    '  -H "Content-Type: application/json" \\\n' +
    "  -d '" + '{"corpus":"<场景库 key>","query":"<检索内容>"}' + "'"
})

/** 与 AgentApiDocsDrawer 相同：同步复制 + 「已复制」/「复制失败」 */
function copyText(text: string): void {
  if (copyTextSync(text)) {
    message.success('已复制')
  } else {
    message.error('复制失败')
  }
}

function goApiKeys(): void {
  apiUsageOpen.value = false
  void router.push({ name: 'api-keys' })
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
          <template #extra>
            <NButton size="small" quaternary @click="apiUsageOpen = true">
              <template #icon><NIcon :component="Terminal2" /></template>
              检索调用方式
            </NButton>
          </template>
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

    <NModal
      v-model:show="apiUsageOpen"
      preset="card"
      style="width: 680px; max-width: 92vw"
    >
      <template #header>
        <div class="api-docs-header">
          <div class="api-docs-header-title">检索调用方式</div>
          <code class="api-docs-agent-id">内置知识库</code>
        </div>
      </template>

      <section class="api-docs-section">
        <p class="api-docs-lead">
          已启用的自定义场景库（不含内置 <code>rule</code> / <code>manual</code>）支持业务方直接检索。
        </p>

        <div class="api-docs-base">
          <span class="api-docs-base-label">Base URL</span>
          <code class="api-docs-base-value">{{ publicApiOrigin }}</code>
          <NButton size="tiny" quaternary @click="copyText(publicApiOrigin)">复制</NButton>
        </div>
        <p class="api-docs-muted">按实际部署替换主机；路径均挂在 <code>/api/v1</code> 下。</p>

        <h3>鉴权</h3>
        <div class="api-docs-table-wrap">
          <table class="api-docs-table">
            <thead>
              <tr>
                <th>Header</th>
                <th>必填</th>
                <th>说明</th>
              </tr>
            </thead>
            <tbody>
              <tr>
                <td><code>Authorization</code></td>
                <td><span class="vc-badge vc-badge-danger">必填</span></td>
                <td><code>Bearer vc_…</code> 业务 API Key；控制台 JWT 无效</td>
              </tr>
              <tr>
                <td><code>Content-Type</code></td>
                <td><span class="vc-badge vc-badge-neutral">POST</span></td>
                <td><code>application/json</code></td>
              </tr>
            </tbody>
          </table>
        </div>
        <div class="api-docs-callout">
          任一有效业务 API Key 可检索所有<strong>已启用</strong>的自定义场景库；已禁用、内置
          <code>rule</code> / <code>manual</code> 或不存在的语料统一返回 404。
        </div>

        <h3>接口</h3>
        <div v-for="ep in PUBLIC_RAG_ENDPOINTS" :key="ep.path" class="api-docs-endpoint-block">
          <div class="api-docs-endpoint">
            <span
              class="api-docs-method"
              :class="ep.method === 'GET' ? 'api-docs-method-get' : 'api-docs-method-post'"
            >{{ ep.method }}</span>
            <code class="api-docs-path">{{ ep.path }}</code>
            <NButton size="tiny" quaternary @click="copyText(publicApiOrigin + ep.path)">复制</NButton>
          </div>
          <div class="api-docs-meta-row">
            <span class="api-docs-meta-label">说明</span>
            <span class="api-docs-meta-tip">{{ ep.desc }}</span>
          </div>
        </div>

        <h3>curl 示例</h3>
        <p class="api-docs-muted">将 <code>{{ KEY_PLACEHOLDER }}</code> 替换为实际 API Key。</p>
        <div class="api-docs-code-block">
          <div class="api-docs-code-head">
            <span>列出可检索语料 curl</span>
            <NButton size="tiny" quaternary @click="copyText(corporaCurl)">复制</NButton>
          </div>
          <pre class="api-docs-code">{{ corporaCurl }}</pre>
        </div>
        <div class="api-docs-code-block">
          <div class="api-docs-code-head">
            <span>检索单个语料 curl</span>
            <NButton size="tiny" quaternary @click="copyText(searchCurl)">复制</NButton>
          </div>
          <pre class="api-docs-code">{{ searchCurl }}</pre>
        </div>
      </section>

      <template #footer>
        <div class="api-docs-footer">
          <NButton v-if="auth.isAdminOrAbove" quaternary @click="goApiKeys">前往 API Keys</NButton>
          <NButton type="primary" @click="apiUsageOpen = false">关闭</NButton>
        </div>
      </template>
    </NModal>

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
code {
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
}
.api-docs-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 10px;
  min-width: 0;
  padding-right: 8px;
}
.api-docs-header-title {
  font-size: 16px;
  font-weight: 650;
  color: var(--vc-text-strong);
  letter-spacing: -0.01em;
}
.api-docs-agent-id {
  padding: 2px 8px;
  border-radius: var(--vc-radius-pill);
  background: var(--vc-accent-wash-lg);
  color: var(--vc-accent);
  font-size: 12px;
  font-weight: 600;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
}
.api-docs-section {
  padding-top: 4px;
}
.api-docs-lead {
  margin: 0 0 12px;
  font-size: 13px;
  line-height: 1.6;
  color: var(--vc-text);
}
.api-docs-muted {
  margin: 0 0 12px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--vc-muted);
}
.api-docs-section h3 {
  margin: 18px 0 8px;
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
  letter-spacing: 0.01em;
}
.api-docs-base {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 6px;
  padding: 8px 10px;
  border: 1px solid #e8eaee;
  border-radius: var(--vc-radius-control);
  background: #fafbfc;
}
.api-docs-base-label {
  flex-shrink: 0;
  font-size: 11px;
  font-weight: 650;
  color: var(--vc-muted);
  text-transform: uppercase;
  letter-spacing: 0.04em;
}
.api-docs-base-value {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  color: var(--vc-text-strong);
}
.api-docs-endpoint-block {
  margin: 0 0 12px;
  border-radius: var(--vc-radius-control);
  overflow: hidden;
  border: 1px solid #e8eaee;
}
.api-docs-endpoint {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  padding: 10px 12px;
  background: #1e2430;
}
.api-docs-method {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 42px;
  padding: 2px 6px;
  border-radius: 4px;
  font-size: 11px;
  font-weight: 700;
  letter-spacing: 0.02em;
  line-height: 1.4;
}
.api-docs-method-post {
  background: rgba(16, 185, 129, 0.18);
  color: #34d399;
}
.api-docs-method-get {
  background: rgba(59, 130, 246, 0.18);
  color: #60a5fa;
}
.api-docs-endpoint .api-docs-path {
  flex: 1;
  min-width: 0;
  overflow-x: auto;
  color: #e8eaed;
  font-size: 12px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  white-space: nowrap;
}
.api-docs-endpoint :deep(.n-button) {
  color: #c4c9d2;
}
.api-docs-meta-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin: 0;
  padding: 8px 12px;
  background: #f7f8fa;
  border-top: 1px solid #e8eaee;
  min-height: 36px;
  box-sizing: border-box;
}
.api-docs-meta-label {
  flex-shrink: 0;
  font-size: 11px;
  font-weight: 650;
  line-height: 18px;
  color: var(--vc-muted);
}
.api-docs-meta-tip {
  margin: 0;
  font-size: 12px;
  line-height: 18px;
  color: var(--vc-muted);
}
.api-docs-table-wrap {
  margin: 0 0 12px;
  overflow-x: auto;
  border: 1px solid #e8eaee;
  border-radius: var(--vc-radius-control);
}
.api-docs-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 12px;
  line-height: 1.45;
}
.api-docs-table th,
.api-docs-table td {
  padding: 8px 10px;
  vertical-align: top;
  text-align: left;
  border-bottom: 1px solid #f0f1f3;
}
.api-docs-table tr:last-child th,
.api-docs-table tr:last-child td {
  border-bottom: 0;
}
.api-docs-table th {
  background: #f7f8fa;
  font-weight: 650;
  color: var(--vc-muted);
  white-space: nowrap;
}
.api-docs-table td {
  color: var(--vc-text);
}
.api-docs-table code {
  font-size: 11px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  color: var(--vc-text-strong);
}
.api-docs-callout {
  margin: 0 0 12px;
  padding: 10px 12px;
  border-left: 3px solid var(--vc-accent);
  border-radius: 0 var(--vc-radius-dense) var(--vc-radius-dense) 0;
  background: var(--vc-accent-wash);
  font-size: 12px;
  line-height: 1.55;
  color: var(--vc-text);
}
.api-docs-code-block {
  margin: 0 0 12px;
  border: 1px solid #e8eaee;
  border-radius: var(--vc-radius-control);
  overflow: hidden;
  background: #f7f8fa;
}
.api-docs-code-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 6px 10px;
  border-bottom: 1px solid #e8eaee;
  background: #fff;
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-muted);
}
.api-docs-code {
  margin: 0;
  padding: 12px;
  font-size: 12px;
  line-height: 1.5;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  color: #2d3340;
  white-space: pre-wrap;
  word-break: break-word;
  overflow-x: auto;
}
.api-docs-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
