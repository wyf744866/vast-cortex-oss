<script setup lang="ts">
import DashboardPage from '@/components/DashboardPage.vue'
import DashboardPanel from '@/components/DashboardPanel.vue'
import { listEvaluation, type EvaluationItem } from '@/api/evaluation'
import { listModels } from '@/api/models'
import { listProjectMatrix, type OverrideCell, type ProjectMatrixRow } from '@/api/projects'
import { listCorpora } from '@/api/rag'
import { listRemoteKnowledge, type RemoteKnowledgeItem } from '@/api/remoteKnowledge'
import { listRemoteMcp, type RemoteMcpItem } from '@/api/remoteMcp'
import { fetchUsageSummary, formatToken, type UsageSummary } from '@/api/usage'
import { useAuthStore } from '@/stores/auth'
import type { SystemModelAssignment } from '@/api/systemModels'
import { useSystemModels } from '@/composables/useSystemModels'
import type { LlmModel, RagCorpusDetail } from '@/types/admin'
import { overviewConnectionSummary } from '@/utils/probeDisplay'
import { ragStatusLabel, ragStatusTagType } from '@/utils/ragStatus'
import {
  SYSTEM_CHAT_ALIAS,
  systemRoleTitle,
} from '@/utils/systemModelLabels'
import { NButton, NEmpty, NSpin, NTag } from 'naive-ui'
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'

const OVERVIEW_CORPUS_PREVIEW_MAX = 8
const OVERVIEW_SKILL_DESC_MAX_CHARS = 48
const OVERVIEW_RESOURCE_NAME_MAX_CHARS = 24
const UNCONFIGURED_LABEL = '未配置'
const MODEL_KEYS = ['default', 'vision', 'embedding', 'rerank', 'ocr']

interface ModelCellView {
  key: string
  override: OverrideCell | null
}

interface ModelResolveView {
  /** 仅项目覆盖项；为空表示全走系统默认 */
  overrides: ModelCellView[]
  /** 仍走默认的键数量 */
  defaultCount: number
}

interface ResourceItemView {
  name: string
}

const router = useRouter()
const auth = useAuthStore()
const isAdmin = computed(() => auth.isAdminOrAbove)
const { refresh, aliasModelId, aliasPresent, defaultPresent, loading, assignments } = useSystemModels()

const catalog = ref<LlmModel[]>([])
const corpora = ref<RagCorpusDetail[]>([])
const remoteKnowledge = ref<RemoteKnowledgeItem[]>([])
const remoteMcp = ref<RemoteMcpItem[]>([])
const evaluationItems = ref<EvaluationItem[]>([])
const matrixRows = ref<ProjectMatrixRow[]>([])
const loadingExtra = ref(false)
const matrixLoading = ref(false)
const usageSummary = ref<UsageSummary | null>(null)

function truncateText(text: string, maxChars: number): string {
  if (text.length <= maxChars) {
    return text
  }
  return `${text.slice(0, maxChars)}…`
}

function modelLabel(alias: string): string {
  if (loading.value && catalog.value.length === 0) {
    return '加载中'
  }
  const id = aliasModelId(alias)
  if (id === '') {
    return UNCONFIGURED_LABEL
  }
  for (const row of catalog.value) {
    if (row.id === id) {
      if (row.name != null && row.name !== '') {
        return row.name
      }
      return id
    }
  }
  return id
}

function enabledSummary(
  items: Array<{ enabled: boolean }>,
  emptyLabel: string,
): string {
  if (loadingExtra.value) {
    return '…'
  }
  if (items.length === 0) {
    return emptyLabel
  }
  let enabled = 0
  for (const item of items) {
    if (item.enabled) {
      enabled += 1
    }
  }
  return `${enabled}/${items.length} 已启用`
}

function orderResourceRows(
  items: Array<{ name: string; kind: string; enabled: boolean }>,
): Array<{ name: string; kind: string }> {
  const enabledRows: Array<{ name: string; kind: string }> = []
  const disabledRows: Array<{ name: string; kind: string }> = []
  for (const item of items) {
    const row = { name: item.name, kind: item.kind }
    if (item.enabled) {
      enabledRows.push(row)
    } else {
      disabledRows.push(row)
    }
  }
  return enabledRows.concat(disabledRows)
}

/** 总览卡片只展示一行，避免多项把卡片撑高导致三列不齐。 */
function resourceDetailLine(
  items: Array<{ name: string; kind: string; enabled: boolean }>,
): string {
  if (loadingExtra.value || items.length === 0) {
    return ''
  }
  const ordered = orderResourceRows(items)
  const first = ordered[0]
  const name = truncateText(first.name, OVERVIEW_RESOURCE_NAME_MAX_CHARS)
  let text = name
  if (first.kind !== '') {
    text = `${name} · ${first.kind}`
  }
  if (ordered.length > 1) {
    text += ` · 等 ${ordered.length} 项`
  }
  return text
}

const systemModelRows = computed((): SystemModelAssignment[] => {
  if (assignments.value == null) {
    return []
  }
  return assignments.value
})

function systemModelTag(row: SystemModelAssignment): {
  type: 'success' | 'warning' | 'default'
  label: string
} {
  const present = aliasPresent(row.alias)
  if (present) {
    return { type: 'success', label: '就绪' }
  }
  if (row.alias === SYSTEM_CHAT_ALIAS) {
    return { type: 'warning', label: '需处理' }
  }
  return { type: 'default', label: '可选' }
}

const gatewayReady = computed(() => defaultPresent())

const mcpCountSummary = computed(() => enabledSummary(remoteMcp.value, '未登记服务'))
const remoteKnowledgeCountSummary = computed(() =>
  enabledSummary(remoteKnowledge.value, '未登记来源'),
)
const evaluationCountSummary = computed(() =>
  enabledSummary(evaluationItems.value, '未登记连接'),
)

const mcpTag = computed(() =>
  overviewConnectionSummary(remoteMcp.value, {
    treatUnverified: true,
    loading: loadingExtra.value,
  }),
)
const remoteKnowledgeTag = computed(() =>
  overviewConnectionSummary(remoteKnowledge.value, { loading: loadingExtra.value }),
)
const evaluationTag = computed(() =>
  overviewConnectionSummary(evaluationItems.value, { loading: loadingExtra.value }),
)

const remoteKnowledgeDetail = computed(() => {
  const rows: Array<{ name: string; kind: string; enabled: boolean }> = []
  for (const item of remoteKnowledge.value) {
    rows.push({ name: item.name, kind: item.type, enabled: item.enabled })
  }
  return resourceDetailLine(rows)
})

const mcpDetail = computed(() => {
  const rows: Array<{ name: string; kind: string; enabled: boolean }> = []
  for (const item of remoteMcp.value) {
    rows.push({ name: item.name, kind: item.transport, enabled: item.enabled })
  }
  return resourceDetailLine(rows)
})

const evaluationDetail = computed(() => {
  const rows: Array<{ name: string; kind: string; enabled: boolean }> = []
  for (const item of evaluationItems.value) {
    rows.push({ name: item.name, kind: item.type, enabled: item.enabled })
  }
  return resourceDetailLine(rows)
})

const enabledCorpora = computed(() => {
  const rows: RagCorpusDetail[] = []
  for (const corpus of corpora.value) {
    if (corpus.enabled) {
      rows.push(corpus)
    }
  }
  return rows
})

const corpusPreview = computed(() => {
  if (enabledCorpora.value.length <= OVERVIEW_CORPUS_PREVIEW_MAX) {
    return enabledCorpora.value
  }
  return enabledCorpora.value.slice(0, OVERVIEW_CORPUS_PREVIEW_MAX)
})

/** 模型解析格：只展开覆盖项，全默认收成一行，避免五行把表撑高。 */
function modelResolveView(row: ProjectMatrixRow): ModelResolveView {
  const models = row.models as unknown as Record<string, OverrideCell | null>
  const overrides: ModelCellView[] = []
  let defaultCount = 0
  for (const key of MODEL_KEYS) {
    const override = models[key] ?? null
    if (override == null) {
      defaultCount += 1
      continue
    }
    overrides.push({ key, override })
  }
  return { overrides, defaultCount }
}

const matrixTableRows = computed(() => {
  const rows: Array<{ row: ProjectMatrixRow; models: ModelResolveView }> = []
  for (const row of matrixRows.value) {
    rows.push({ row, models: modelResolveView(row) })
  }
  return rows
})

function resourceNames(items: ResourceItemView[], emptyLabel: string): string {
  if (items.length === 0) {
    return emptyLabel
  }
  const names = items.map((item) => item.name)
  if (names.length <= 3) {
    return names.join('、')
  }
  return `${names.slice(0, 3).join('、')} 等 ${names.length} 项`
}

function go(name: string, query?: Record<string, string>): void {
  void router.push({ name, query })
}

/** 矩阵行点击 → 对应 API Key 详情。 */
function gotoKeyDetail(row: ProjectMatrixRow): void {
  void router.push({ name: 'api-keys', query: { key: row.apiKeyId } })
}

function goCorpus(key: string): void {
  if (key === '') {
    return
  }
  void router.push({ name: 'knowledge-detail', params: { key } })
}

function corpusStatusText(corpus: RagCorpusDetail): string {
  if (corpus.index?.status != null && corpus.index.status !== '') {
    return ragStatusLabel(corpus.index.status)
  }
  return '未索引'
}

function corpusStatusType(corpus: RagCorpusDetail) {
  return ragStatusTagType(corpus.index?.status)
}

async function loadExtras(): Promise<void> {
  loadingExtra.value = true
  matrixLoading.value = true
  try {
    // user 角色仅能读知识库/模型；MCP、评测、矩阵为 admin+，逐项容错避免整页清空
    const [corpusResult, modelsResult, mcpResult, knowledgeResult, evaluationResult, matrixResult] =
      await Promise.allSettled([
        listCorpora(),
        listModels(),
        listRemoteMcp(),
        listRemoteKnowledge(),
        listEvaluation(),
        listProjectMatrix(),
      ])
    corpora.value = corpusResult.status === 'fulfilled' ? corpusResult.value : []
    catalog.value = modelsResult.status === 'fulfilled' ? modelsResult.value : []
    remoteMcp.value = mcpResult.status === 'fulfilled' ? mcpResult.value : []
    remoteKnowledge.value = knowledgeResult.status === 'fulfilled' ? knowledgeResult.value : []
    evaluationItems.value = evaluationResult.status === 'fulfilled' ? evaluationResult.value : []
    matrixRows.value = matrixResult.status === 'fulfilled' ? matrixResult.value : []
  } finally {
    loadingExtra.value = false
    matrixLoading.value = false
  }
}

async function loadUsage(): Promise<void> {
  try {
    usageSummary.value = await fetchUsageSummary()
  } catch {
    usageSummary.value = null
  }
}

onMounted(() => {
  void refresh()
  void loadExtras()
  void loadUsage()
})
</script>

<template>
  <DashboardPage
    title="总览"
    description="查看系统模型与外部能力是否就绪，并按项目查看资源分配。"
  >
    <template #actions>
      <NButton secondary :loading="loadingExtra" @click="loadExtras">刷新</NButton>
    </template>

    <div class="readiness-banner" :class="gatewayReady ? 'readiness-banner-ok' : 'readiness-banner-warn'">
      <span class="readiness-title">{{ gatewayReady ? '模型网关可用' : '模型网关尚未就绪' }}</span>
      <span class="readiness-desc">
        <template v-if="gatewayReady">
          系统对话模型已配置，可以使用本服务网关。
        </template>
        <template v-else>
          请先在「模型管理」中配置系统对话模型。
        </template>
      </span>
    </div>

    <section class="overview-section">
      <div class="section-head">
        <h2 class="section-title">近 7 日用量概览</h2>
        <button type="button" class="section-link" @click="go('usage')">查看用量统计</button>
      </div>
      <button type="button" class="usage-overview-card" @click="go('usage')">
        <div class="usage-overview-grid" :class="{ 'usage-overview-grid-admin': isAdmin }">
          <div v-if="isAdmin" class="usage-overview-metric">
            <div class="stat-label">网关调用</div>
            <div class="stat-value">{{ usageSummary?.gateway?.total ?? '—' }}</div>
            <div class="stat-label">总 Token {{ formatToken(usageSummary?.gateway?.totalTokens) }}</div>
          </div>
          <div class="usage-overview-metric">
            <div class="stat-label">Agent Run</div>
            <div class="stat-value">{{ usageSummary?.agent?.total ?? '—' }}</div>
            <div class="stat-label">总 Token {{ formatToken(usageSummary?.agent?.totalTokens) }}</div>
          </div>
        </div>
      </button>
    </section>

    <section class="overview-section">
      <div class="section-head">
        <h2 class="section-title">系统模型</h2>
        <button type="button" class="section-link" @click="go('models', { tab: 'system' })">
          去模型管理
        </button>
      </div>
      <div class="stat-grid">
        <button
          v-for="row in systemModelRows"
          :key="row.alias"
          type="button"
          class="stat-card"
          @click="go('models', { tab: 'system' })"
        >
          <div class="stat-label">{{ systemRoleTitle(row) }}</div>
          <div class="stat-value">{{ modelLabel(row.alias) }}</div>
          <NTag size="small" :type="systemModelTag(row).type" :bordered="false">
            {{ systemModelTag(row).label }}
          </NTag>
        </button>
      </div>
    </section>

    <section class="overview-section">
      <div class="section-head">
        <h2 class="section-title">能力与外部资源</h2>
      </div>
      <div class="stat-grid stat-grid-3">
        <button type="button" class="stat-card" @click="go('knowledge', { tab: 'remote' })">
          <div class="stat-label">外部知识来源</div>
          <div class="stat-value">{{ remoteKnowledgeCountSummary }}</div>
          <NTag size="small" :type="remoteKnowledgeTag.type" :bordered="false">
            {{ remoteKnowledgeTag.label }}
          </NTag>
          <div v-if="remoteKnowledgeDetail !== ''" class="stat-detail">{{ remoteKnowledgeDetail }}</div>
        </button>
        <button type="button" class="stat-card" @click="go('mcp')">
          <div class="stat-label">MCP 工具</div>
          <div class="stat-value">{{ mcpCountSummary }}</div>
          <NTag size="small" :type="mcpTag.type" :bordered="false">
            {{ mcpTag.label }}
          </NTag>
          <div v-if="mcpDetail !== ''" class="stat-detail">{{ mcpDetail }}</div>
        </button>
        <button type="button" class="stat-card" @click="go('evaluation')">
          <div class="stat-label">评测系统</div>
          <div class="stat-value">{{ evaluationCountSummary }}</div>
          <NTag size="small" :type="evaluationTag.type" :bordered="false">
            {{ evaluationTag.label }}
          </NTag>
          <div v-if="evaluationDetail !== ''" class="stat-detail">{{ evaluationDetail }}</div>
        </button>
      </div>
    </section>

    <section class="overview-section">
      <div class="section-head">
        <h2 class="section-title">项目 × 资源矩阵</h2>
      </div>
      <DashboardPanel :padded="false">
        <div class="matrix-scroll">
          <NSpin :show="matrixLoading">
            <NEmpty
              v-if="!matrixLoading && matrixRows.length === 0"
              description="尚无项目（先到「API Keys」创建）"
              size="small"
              class="panel-empty"
            />
            <table v-else class="matrix-table">
              <thead>
                <tr>
                  <th class="col-project">项目</th>
                  <th>模型解析</th>
                  <th>知识</th>
                  <th>MCP</th>
                  <th>评测</th>
                </tr>
              </thead>
              <tbody>
              <tr
                v-for="entry in matrixTableRows"
                :key="entry.row.project"
                class="matrix-row"
                @click="gotoKeyDetail(entry.row)"
              >
                  <td class="col-project">{{ entry.row.project }}</td>
                  <td>
                    <template v-if="entry.models.overrides.length === 0">
                      <span class="model-default">全部默认</span>
                    </template>
                    <template v-else>
                      <div
                        v-for="cell in entry.models.overrides"
                        :key="cell.key"
                        class="model-cell"
                      >
                        <span class="model-key">{{ cell.key }}</span>
                        <span class="model-target">→ {{ cell.override?.label || cell.override?.value }}</span>
                        <NTag
                          v-if="cell.override != null && !cell.override.usable"
                          size="tiny"
                          type="error"
                          :bordered="false"
                        >
                          已失效
                        </NTag>
                      </div>
                      <div
                        v-if="entry.models.defaultCount > 0"
                        class="model-default model-default-rest"
                      >
                        其余 {{ entry.models.defaultCount }} 项默认
                      </div>
                    </template>
                  </td>
                  <td>
                    <span class="resource-cell" :class="{ 'resource-empty': entry.row.knowledge.length === 0 }">
                      {{ resourceNames(entry.row.knowledge, '—') }}
                    </span>
                  </td>
                  <td>
                    <span class="resource-cell" :class="{ 'resource-empty': entry.row.mcp.length === 0 }">
                      {{ resourceNames(entry.row.mcp, '—') }}
                    </span>
                  </td>
                  <td>
                    <span class="resource-cell" :class="{ 'resource-empty': entry.row.evaluation.length === 0 }">
                      {{ resourceNames(entry.row.evaluation, '未绑定') }}
                    </span>
                  </td>
                </tr>
              </tbody>
            </table>
          </NSpin>
        </div>
      </DashboardPanel>
    </section>

    <section class="overview-section">
      <div class="section-head">
        <h2 class="section-title">内置知识库</h2>
        <div class="section-head-extra">
          <span class="panel-meta">已启用 {{ enabledCorpora.length }} / {{ corpora.length }}</span>
          <button type="button" class="section-link" @click="go('knowledge', { tab: 'builtin' })">
            管理知识库
          </button>
        </div>
      </div>
      <DashboardPanel :padded="false">
        <div class="panel-scroll">
          <NSpin :show="loadingExtra">
            <NEmpty
              v-if="!loadingExtra && enabledCorpora.length === 0"
              description="暂无已启用场景库"
              size="small"
              class="panel-empty"
            />
            <ul v-else class="resource-list">
              <li v-for="corpus in corpusPreview" :key="corpus.key" class="resource-row">
                <button type="button" class="resource-main" @click="goCorpus(corpus.key)">
                  <span class="resource-head">
                    <span class="resource-name">{{ corpus.displayName || corpus.key }}</span>
                    <NTag size="small" :type="corpusStatusType(corpus)" :bordered="false">
                      {{ corpusStatusText(corpus) }}
                    </NTag>
                  </span>
                  <span class="resource-desc">
                    {{ corpus.key }} · {{ corpus.documentCount }} 篇文档
                    <template v-if="corpus.description !== ''">
                      · {{ truncateText(corpus.description, OVERVIEW_SKILL_DESC_MAX_CHARS) }}
                    </template>
                  </span>
                </button>
              </li>
            </ul>
            <p
              v-if="!loadingExtra && enabledCorpora.length > OVERVIEW_CORPUS_PREVIEW_MAX"
              class="panel-more"
            >
              另有 {{ enabledCorpora.length - OVERVIEW_CORPUS_PREVIEW_MAX }} 个场景库，前往知识库页查看
            </p>
          </NSpin>
        </div>
      </DashboardPanel>
    </section>
  </DashboardPage>
</template>

<style scoped>
.readiness-banner {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 12px 16px;
  border-radius: var(--vc-radius-card);
  border: 1px solid #e6e8ec;
}
.readiness-banner-ok {
  background: #f3fbf6;
  border-color: #cfe8d8;
}
.readiness-banner-warn {
  background: #fff8f0;
  border-color: #f0dcc4;
}
.readiness-title {
  font-size: 14px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.readiness-desc {
  font-size: 13px;
  line-height: 1.5;
  color: #6b7280;
}
.overview-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.overview-section + .overview-section {
  margin-top: 22px;
}
.section-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}
.section-head-extra {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-shrink: 0;
}
.section-title {
  margin: 0;
  font-size: 17px;
  font-weight: 650;
  letter-spacing: -0.01em;
  line-height: 1.35;
  color: var(--vc-text-strong);
}
.section-link {
  border: 0;
  background: transparent;
  padding: 0;
  font: inherit;
  font-size: 13px;
  color: var(--vc-accent);
  cursor: pointer;
  white-space: nowrap;
}
.section-link:hover {
  text-decoration: underline;
}
.stat-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
}
.stat-grid-3 {
  grid-template-columns: repeat(3, minmax(0, 1fr));
}
.stat-card {
  text-align: left;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  padding: 16px;
  cursor: pointer;
  font: inherit;
  color: inherit;
  display: flex;
  flex-direction: column;
  gap: 8px;
  min-height: 118px;
  box-shadow: 0 1px 2px rgba(67, 72, 91, 0.03);
}
.stat-card:hover {
  border-color: var(--vc-accent-edge);
  box-shadow: 0 0 0 1px var(--vc-accent-ring-soft);
}
.stat-label {
  font-size: 12px;
  font-weight: 600;
  color: #8b909a;
}
.stat-value {
  font-size: 18px;
  font-weight: 650;
  color: var(--vc-text-strong);
  line-height: 1.25;
  flex: 1;
  word-break: break-word;
}
.stat-detail {
  font-size: 12px;
  line-height: 1.4;
  color: #8b909a;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.matrix-scroll {
  min-height: 160px;
  overflow-x: auto;
}
.matrix-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}
.matrix-table th {
  text-align: left;
  font-size: 12px;
  font-weight: 600;
  color: #8b909a;
  padding: 10px 14px;
  border-bottom: 1px solid #eef0f3;
  white-space: nowrap;
}
.matrix-table td {
  padding: 12px 14px;
  border-bottom: 1px solid #eef0f3;
  vertical-align: top;
}
.matrix-row {
  cursor: pointer;
}
.matrix-row:hover {
  background: #fafbfc;
}
.col-project {
  font-weight: 650;
  color: var(--vc-text-strong);
  white-space: nowrap;
}
.model-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 2px 0;
  white-space: nowrap;
}
.model-key {
  font-size: 12px;
  min-width: 72px;
  color: var(--vc-text-strong);
}
.model-target {
  font-weight: 600;
  color: var(--vc-text-strong);
}
.model-default {
  font-size: 12px;
  color: #a0a5ae;
}
.model-default-rest {
  margin-top: 2px;
}
.usage-overview-card {
  width: 100%;
  border: 1px solid #eef0f3;
  background: #fff;
  border-radius: 12px;
  padding: 16px;
  text-align: left;
  cursor: pointer;
}
.usage-overview-grid {
  display: grid;
  grid-template-columns: 1fr;
  gap: 16px;
}
.usage-overview-grid-admin {
  grid-template-columns: repeat(2, minmax(0, 1fr));
}
.usage-overview-metric {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.resource-cell {
  display: inline-block;
  max-width: 260px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: bottom;
  color: var(--vc-text-strong);
}
.resource-empty {
  color: #a0a5ae;
}
.panel-meta {
  font-size: 12px;
  line-height: 22px;
  color: #8b909a;
  white-space: nowrap;
}
.panel-scroll {
  min-height: 220px;
}
.panel-empty {
  padding: 28px 16px;
}
.resource-list {
  list-style: none;
  margin: 0;
  padding: 0;
}
.resource-row {
  border-bottom: 1px solid #eef0f3;
}
.resource-row:last-child {
  border-bottom: 0;
}
.resource-main {
  width: 100%;
  border: 0;
  background: transparent;
  padding: 12px 16px;
  text-align: left;
  cursor: pointer;
  font: inherit;
  color: inherit;
}
.resource-main:hover {
  background: #fafbfc;
}
.resource-head {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.resource-name {
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.resource-desc {
  display: block;
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.5;
  color: #6b7280;
  word-break: break-word;
}
.panel-more {
  margin: 0;
  padding: 10px 16px 14px;
  font-size: 12px;
  color: #8b909a;
}
@media (max-width: 960px) {
  .stat-grid,
  .stat-grid-3 {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}
@media (max-width: 640px) {
  .stat-grid,
  .stat-grid-3 {
    grid-template-columns: 1fr;
  }
}
</style>
