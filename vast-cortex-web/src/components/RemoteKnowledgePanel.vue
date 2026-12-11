<script setup lang="ts">
import { listApiKeys } from '@/api/apiKeys'
import { useAuthStore } from '@/stores/auth'
import {
  createRemoteKnowledge,
  deleteRemoteKnowledge,
  getRemoteKnowledge,
  listRemoteDatasets,
  listRemoteKnowledge,
  refreshRemoteKnowledgeProbe,
  saveRemoteKnowledgeProjects,
  trialSearchRemote,
  updateRemoteKnowledge,
  type RemoteKnowledgeItem,
  type RemoteSearchBody,
  type RemoteSearchHit,
  type RetrievalConfigWriteBody,
} from '@/api/remoteKnowledge'
import DashboardPanel from '@/components/DashboardPanel.vue'
import { useResizableTableColumns } from '@/composables/useResizableTableColumns'
import {
  PROBE_REFRESH_ACTION_LABEL,
  PROBE_REFRESH_DONE_MESSAGE,
  PROBE_REFRESH_TIMEOUT_MESSAGE,
  PROBE_REFRESH_TRIGGERED_MESSAGE,
} from '@/constants/probe'
import {
  REMOTE_KNOWLEDGE_DATASET_PAGE_SIZE,
  REMOTE_KNOWLEDGE_DATASET_SCROLL_BOTTOM_GAP_PX,
  REMOTE_KNOWLEDGE_DATASET_SEARCH_DEBOUNCE_MS,
  REMOTE_KNOWLEDGE_EXTRA_VECTOR_WEIGHT_KEY,
  REMOTE_KNOWLEDGE_RESULT_MAX_CHARS_DEFAULT,
  REMOTE_KNOWLEDGE_RESULT_MAX_CHARS_MAX,
  REMOTE_KNOWLEDGE_SIMILARITY_THRESHOLD_DEFAULT,
  REMOTE_KNOWLEDGE_TOP_K_DEFAULT,
  REMOTE_KNOWLEDGE_TOP_K_MAX,
  REMOTE_KNOWLEDGE_TRIAL_MAX_DATASETS,
  REMOTE_KNOWLEDGE_VECTOR_SIMILARITY_WEIGHT_DEFAULT,
} from '@/constants/remoteKnowledge'
import { renderProbeExpand } from '@/utils/probeDisplay'
import { renderProjectAnnotationCell } from '@/utils/projectAnnotationDisplay'
import { waitForLastProbeAtChange } from '@/utils/probeRefresh'
import { ragSearchScoreLabel, ragSearchScorePercent } from '@/utils/ragStatus'
import {
  NButton,
  NDataTable,
  NForm,
  NFormItem,
  NInput,
  NInputNumber,
  NModal,
  NSelect,
  NSwitch,
  NTag,
  useDialog,
  useMessage,
  type DataTableColumns,
} from 'naive-ui'
import { computed, h, onBeforeUnmount, onMounted, ref, type VNode } from 'vue'

const RAGFLOW_TYPE = 'ragflow'
const TABLE_ID = 'remote-knowledge'
const COL_MIN_WIDTH = 72
const COL_WIDTH_NAME = 148
const COL_WIDTH_TYPE = 108
const COL_WIDTH_BASE_URL = 240
const COL_WIDTH_PROJECTS = 160
const COL_WIDTH_ENABLED = 72
const COL_WIDTH_ACTIONS = 296
const EDITOR_MODAL_WIDTH = '600px'
const TRIAL_MODAL_WIDTH = '720px'
/** 与内置库检索验证预览行数对齐；折叠高度 1.65em × 行数 */
const TRIAL_HIT_PREVIEW_MAX_LINES = 6
const TRIAL_HIT_COLLAPSED_MAX_HEIGHT = `${1.65 * TRIAL_HIT_PREVIEW_MAX_LINES}em`
/** 少换行但正文很长时也折叠 */
const TRIAL_HIT_PREVIEW_MAX_CHARS = 360
const PROJECTS_ALL_AVAILABLE_LABEL = '所有项目可用'
const COL_ALIGN = 'center' as const
const TABLE_SCROLL_X =
  COL_WIDTH_NAME +
  COL_WIDTH_TYPE +
  COL_WIDTH_BASE_URL +
  COL_WIDTH_PROJECTS +
  COL_WIDTH_ENABLED +
  COL_WIDTH_ACTIONS

const { colWidth, onColumnResize } = useResizableTableColumns(TABLE_ID)

function cellCenter(content: VNode | string): VNode {
  return h('div', { class: 'cell-center' }, typeof content === 'string' ? content : [content])
}

const message = useMessage()
const auth = useAuthStore()
const dialog = useDialog()

const items = ref<RemoteKnowledgeItem[]>([])
const loading = ref(false)
const editorOpen = ref(false)
const saving = ref(false)
/** 编辑态详情已加载（含 apiKey）；失败时禁止保存 */
const editorDetailReady = ref(false)
const editingId = ref('')
const expandedRowKeys = ref<string[]>([])

const formName = ref('')
const formBaseUrl = ref('')
const formApiKey = ref('')
const formEnabled = ref(true)
const formProjects = ref<string[]>([])
const projectOptions = ref<{ label: string; value: string }[]>([])
const probingId = ref('')

// 检索验证
const trialOpen = ref(false)
const trialRow = ref<RemoteKnowledgeItem | null>(null)
const trialQuery = ref('')
const trialDatasetIds = ref<string[]>([])
const trialSearching = ref(false)
const trialDone = ref(false)
const trialError = ref('')
const trialHits = ref<RemoteSearchHit[]>([])
/** 展开态用对象而非 Set，保证模板依赖可追踪 */
const expandedHitMap = ref<Record<number, true>>({})
const trialTopK = ref<number | null>(null)
const trialSimilarityThreshold = ref<number | null>(null)
const trialResultMaxChars = ref<number | null>(null)
const trialVectorWeight = ref<number | null>(null)
const datasetListItems = ref<{ label: string; value: string }[]>([])
const datasetNameCache = ref<Record<string, string>>({})
const datasetTotal = ref(0)
const datasetPage = ref(0)
const datasetKeyword = ref('')
const datasetLoading = ref(false)
let datasetSearchTimer: ReturnType<typeof setTimeout> | undefined
// 递增序号：丢弃过期的数据集请求结果
let datasetRequestSeq = 0

const columns = computed<DataTableColumns<RemoteKnowledgeItem>>(() => [
  {
    type: 'expand',
    renderExpand: (row) => renderProbeExpand(row),
  },
  {
    title: '名称',
    key: 'name',
    width: colWidth('name', COL_WIDTH_NAME),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: 'left',
    titleAlign: 'left',
    ellipsis: { tooltip: true },
  },
  {
    title: '类型',
    key: 'type',
    width: colWidth('type', COL_WIDTH_TYPE),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: COL_ALIGN,
    titleAlign: COL_ALIGN,
    render: (row) =>
      cellCenter(h(NTag, { size: 'small', type: 'info', bordered: false }, () => row.type)),
  },
  {
    title: '地址',
    key: 'baseUrl',
    width: colWidth('baseUrl', COL_WIDTH_BASE_URL),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: 'left',
    titleAlign: 'left',
    ellipsis: { tooltip: true },
  },
  {
    title: '关联项目',
    key: 'projects',
    width: colWidth('projects', COL_WIDTH_PROJECTS),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: 'left',
    titleAlign: 'left',
    ellipsis: { tooltip: true },
    render: (row) => renderProjectAnnotationCell(row.projects, PROJECTS_ALL_AVAILABLE_LABEL),
  },
  {
    title: '启用',
    key: 'enabled',
    width: colWidth('enabled', COL_WIDTH_ENABLED),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: COL_ALIGN,
    titleAlign: COL_ALIGN,
    render: (row) =>
      cellCenter(
        h(
          NTag,
          {
            size: 'small',
            bordered: false,
            type: row.enabled ? 'success' : 'default',
          },
          () => (row.enabled ? '是' : '否'),
        ),
      ),
  },
  {
    title: '操作',
    key: 'actions',
    width: colWidth('actions', COL_WIDTH_ACTIONS),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: COL_ALIGN,
    titleAlign: COL_ALIGN,
    render: (row) =>
      cellCenter(
        h('div', { class: 'row-actions row-actions-center' }, [
          auth.isAdminOrAbove
            ? h(
              'button',
              {
                type: 'button',
                class: 'row-act row-act-default',
                onClick: () => {
                  void openEdit(row)
                },
              },
              '编辑',
            )
            : null,
          row.enabled
            ? h(
              'button',
              {
                type: 'button',
                class: 'row-act row-act-default',
                title: '检索验证',
                onClick: () => openTrial(row),
              },
              '验证',
            )
            : null,
          h(
            'button',
            {
              type: 'button',
              class: 'row-act row-act-default',
              disabled: probingId.value === row.id,
              onClick: () => {
                void refreshProbe(row)
              },
            },
            PROBE_REFRESH_ACTION_LABEL,
          ),
          auth.isAdminOrAbove
            ? h(
              'button',
              {
                type: 'button',
                class: 'row-act row-act-danger',
                onClick: () => confirmDelete(row),
              },
              '删除',
            )
            : null,
        ]),
      ),
  },
])

async function load(): Promise<void> {
  loading.value = true
  try {
    items.value = await listRemoteKnowledge()
    syncExpandedRowKeys()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '加载远程知识库失败')
  } finally {
    loading.value = false
  }
}

/** 默认展开第一行；刷新后保留仍存在的展开项，否则回落到第一行。 */
function syncExpandedRowKeys(): void {
  if (items.value.length === 0) {
    expandedRowKeys.value = []
    return
  }
  const idSet = new Set<string>()
  for (const item of items.value) {
    idSet.add(item.id)
  }
  const kept: string[] = []
  for (const key of expandedRowKeys.value) {
    if (idSet.has(key)) {
      kept.push(key)
    }
  }
  if (kept.length === 0) {
    expandedRowKeys.value = [items.value[0].id]
  } else {
    expandedRowKeys.value = kept
  }
}

function openCreate(): void {
  editingId.value = ''
  formName.value = ''
  formBaseUrl.value = ''
  formApiKey.value = ''
  formEnabled.value = true
  formProjects.value = []
  editorDetailReady.value = true
  editorOpen.value = true
}

function resetTrialRetrievalForm(): void {
  trialTopK.value = null
  trialSimilarityThreshold.value = null
  trialResultMaxChars.value = null
  trialVectorWeight.value = null
}

/** 只下发用户填了的数；全空则不传 retrievalConfig（用代码缺省） */
function buildTrialRetrievalConfigBody(): RetrievalConfigWriteBody | undefined {
  const extra: Record<string, number> = {}
  if (trialVectorWeight.value !== null) {
    extra[REMOTE_KNOWLEDGE_EXTRA_VECTOR_WEIGHT_KEY] = trialVectorWeight.value
  }
  const hasExtra = Object.keys(extra).length > 0
  if (
    trialTopK.value === null &&
    trialSimilarityThreshold.value === null &&
    trialResultMaxChars.value === null &&
    !hasExtra
  ) {
    return undefined
  }
  return {
    topK: trialTopK.value,
    similarityThreshold: trialSimilarityThreshold.value,
    resultMaxChars: trialResultMaxChars.value,
    extra: hasExtra ? extra : undefined,
  }
}

async function openEdit(row: RemoteKnowledgeItem): Promise<void> {
  editingId.value = row.id
  formName.value = row.name
  formBaseUrl.value = row.baseUrl
  formApiKey.value = ''
  formEnabled.value = row.enabled
  formProjects.value = [...(row.projects ?? [])]
  editorDetailReady.value = false
  editorOpen.value = true
  try {
    const detail = await getRemoteKnowledge(row.id)
    formApiKey.value = detail.apiKey
    editorDetailReady.value = true
  } catch (err) {
    message.error(err instanceof Error ? err.message : '读取连接失败')
    editorOpen.value = false
    editorDetailReady.value = false
  }
}

async function refreshProbe(row: RemoteKnowledgeItem): Promise<void> {
  if (probingId.value !== '') {
    return
  }
  probingId.value = row.id
  const previousLastProbeAt = row.lastProbeAt
  try {
    await refreshRemoteKnowledgeProbe(row.id)
    message.success(PROBE_REFRESH_TRIGGERED_MESSAGE)
    const outcome = await waitForLastProbeAtChange(previousLastProbeAt, async () => {
      const detail = await getRemoteKnowledge(row.id)
      return detail.lastProbeAt
    })
    await load()
    if (outcome === 'updated') {
      message.success(PROBE_REFRESH_DONE_MESSAGE)
    } else {
      message.info(PROBE_REFRESH_TIMEOUT_MESSAGE)
    }
  } catch (err) {
    message.error(err instanceof Error ? err.message : '触发探活失败')
  } finally {
    probingId.value = ''
  }
}

async function save(): Promise<void> {
  if (formName.value.trim() === '' || formBaseUrl.value.trim() === '') {
    message.warning('名称和地址不能为空')
    return
  }
  if (editingId.value === '' && formApiKey.value.trim() === '') {
    message.warning('API Key 不能为空')
    return
  }
  if (editingId.value !== '' && !editorDetailReady.value) {
    message.warning('连接详情未加载完成，请重新打开编辑')
    return
  }
  saving.value = true
  try {
    const body = {
      name: formName.value.trim(),
      type: RAGFLOW_TYPE,
      baseUrl: formBaseUrl.value.trim(),
      apiKey: formApiKey.value,
      enabled: formEnabled.value,
    }
    let savedId = editingId.value
    if (editingId.value === '') {
      const created = await createRemoteKnowledge(body)
      savedId = created.id
    } else {
      await updateRemoteKnowledge(editingId.value, body)
    }
    // 项目关联独立提交：失败只提示，不回滚连接保存
    if (savedId !== '') {
      try {
        await saveRemoteKnowledgeProjects(savedId, formProjects.value)
      } catch (err) {
        message.warning(err instanceof Error ? err.message : '项目关联保存失败')
      }
    }
    editorOpen.value = false
    await load()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    saving.value = false
  }
}

function openTrial(row: RemoteKnowledgeItem): void {
  trialRow.value = row
  trialQuery.value = ''
  trialDatasetIds.value = []
  trialDone.value = false
  trialError.value = ''
  trialHits.value = []
  expandedHitMap.value = {}
  resetTrialRetrievalForm()
  datasetKeyword.value = ''
  datasetListItems.value = []
  datasetNameCache.value = {}
  datasetTotal.value = 0
  datasetPage.value = 0
  trialOpen.value = true
  void loadDatasets(true)
}

/** reset=true：从第 1 页重新加载；否则追加下一页 */
async function loadDatasets(reset: boolean): Promise<void> {
  const row = trialRow.value
  if (row === null) {
    return
  }
  const nextPage = reset ? 1 : datasetPage.value + 1
  datasetRequestSeq += 1
  const seq = datasetRequestSeq
  datasetLoading.value = true
  try {
    const page = await listRemoteDatasets(row.id, {
      page: nextPage,
      pageSize: REMOTE_KNOWLEDGE_DATASET_PAGE_SIZE,
      keyword: datasetKeyword.value,
    })
    if (seq !== datasetRequestSeq) {
      return
    }
    const loaded: { label: string; value: string }[] = reset ? [] : [...datasetListItems.value]
    const cache = { ...datasetNameCache.value }
    for (const item of page.items) {
      loaded.push({ label: item.name, value: item.id })
      cache[item.id] = item.name
    }
    datasetListItems.value = loaded
    datasetNameCache.value = cache
    datasetTotal.value = page.total
    datasetPage.value = nextPage
  } catch (err) {
    if (seq === datasetRequestSeq) {
      message.error(err instanceof Error ? err.message : '加载数据集失败')
    }
  } finally {
    if (seq === datasetRequestSeq) {
      datasetLoading.value = false
    }
  }
}

function onDatasetSearch(keyword: string): void {
  datasetKeyword.value = keyword.trim()
  if (datasetSearchTimer !== undefined) {
    clearTimeout(datasetSearchTimer)
  }
  datasetSearchTimer = setTimeout(() => {
    void loadDatasets(true)
  }, REMOTE_KNOWLEDGE_DATASET_SEARCH_DEBOUNCE_MS)
}

function onDatasetScroll(event: Event): void {
  const el = event.currentTarget as HTMLElement | null
  if (el === null || datasetLoading.value) {
    return
  }
  if (datasetListItems.value.length >= datasetTotal.value) {
    return
  }
  if (el.scrollTop + el.clientHeight >= el.scrollHeight - REMOTE_KNOWLEDGE_DATASET_SCROLL_BOTTOM_GAP_PX) {
    void loadDatasets(false)
  }
}

function onDatasetSelectionChange(ids: string[]): void {
  if (ids.length > REMOTE_KNOWLEDGE_TRIAL_MAX_DATASETS) {
    message.warning(`最多选择 ${REMOTE_KNOWLEDGE_TRIAL_MAX_DATASETS} 个数据集`)
    trialDatasetIds.value = ids.slice(0, REMOTE_KNOWLEDGE_TRIAL_MAX_DATASETS)
    return
  }
  trialDatasetIds.value = ids
}

async function runTrialSearch(): Promise<void> {
  const row = trialRow.value
  if (row === null || trialSearching.value) {
    return
  }
  if (trialDatasetIds.value.length === 0) {
    message.warning('请先选择数据集')
    return
  }
  const query = trialQuery.value.trim()
  if (query === '') {
    message.warning('请输入检索问题')
    return
  }
  trialSearching.value = true
  trialDone.value = false
  trialError.value = ''
  trialHits.value = []
  expandedHitMap.value = {}
  try {
    const body: RemoteSearchBody = {
      query,
      datasetIds: trialDatasetIds.value,
    }
    const retrievalConfig = buildTrialRetrievalConfigBody()
    if (retrievalConfig !== undefined) {
      body.retrievalConfig = retrievalConfig
    }
    const result = await trialSearchRemote(row.id, body)
    trialHits.value = result.hits
    trialDone.value = true
  } catch (err) {
    trialError.value = err instanceof Error ? err.message : '检索验证失败'
  } finally {
    trialSearching.value = false
  }
}

/** 已选项不在当前列表页时（如换了名称筛选），用缓存的名称兜底显示 */
const datasetOptions = computed<{ label: string; value: string }[]>(() => {
  const options = [...datasetListItems.value]
  const present = new Set<string>()
  for (const option of options) {
    present.add(option.value)
  }
  for (const id of trialDatasetIds.value) {
    if (!present.has(id)) {
      const cached = datasetNameCache.value[id]
      options.push({ label: cached === undefined ? id : cached, value: id })
    }
  }
  return options
})

function trialHitScorePercent(hit: RemoteSearchHit): number | null {
  return ragSearchScorePercent(hit.score)
}

function trialHitNeedsExpand(text: string): boolean {
  if (text === '') {
    return false
  }
  if (text.split(/\r?\n/).length > TRIAL_HIT_PREVIEW_MAX_LINES) {
    return true
  }
  return text.length > TRIAL_HIT_PREVIEW_MAX_CHARS
}

function isHitExpanded(index: number): boolean {
  return expandedHitMap.value[index] === true
}

function toggleHitExpanded(index: number): void {
  const next = { ...expandedHitMap.value }
  if (next[index] === true) {
    delete next[index]
  } else {
    next[index] = true
  }
  expandedHitMap.value = next
}

function confirmDelete(row: RemoteKnowledgeItem): void {
  dialog.warning({
    title: '删除外部知识来源',
    content: `确认删除「${row.name}」？`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: () => {
      void deleteRemoteKnowledge(row.id)
        .then(() => load())
        .catch((err: unknown) => {
          message.error(err instanceof Error ? err.message : '删除失败')
        })
    },
  })
}

onBeforeUnmount(() => {
  if (datasetSearchTimer !== undefined) {
    clearTimeout(datasetSearchTimer)
  }
})

onMounted(() => {
  void load()
  // 项目下拉数据源（项目 ≡ API Key）；失败不阻塞主列表
  if (auth.isAdminOrAbove) {
    void listApiKeys().then((rows) => {
      projectOptions.value = rows.map((row) => ({ label: row.name, value: row.name }))
    }).catch(() => undefined)
  }
})

defineExpose({
  openCreate,
  reload: load,
})
</script>

<template>
  <DashboardPanel title="外部来源" :padded="false">
    <NDataTable
      :columns="columns"
      :data="items"
      :loading="loading"
      :bordered="false"
      :single-line="true"
      :scroll-x="TABLE_SCROLL_X"
      :row-key="(row) => row.id"
      v-model:expanded-row-keys="expandedRowKeys"
      :on-unstable-column-resize="onColumnResize"
      class="remote-knowledge-table"
    />
  </DashboardPanel>
  <NModal
    v-model:show="editorOpen"
    preset="card"
    :title="editingId === '' ? '新增外部知识来源' : '编辑外部知识来源'"
    :style="{ width: EDITOR_MODAL_WIDTH }"
  >
    <NForm label-placement="top">
      <NFormItem label="名称">
        <NInput v-model:value="formName" />
      </NFormItem>
      <NFormItem label="地址">
        <NInput v-model:value="formBaseUrl" placeholder="https://ragflow.example" />
      </NFormItem>
      <NFormItem label="类型">
        <NInput :value="RAGFLOW_TYPE" disabled />
      </NFormItem>
      <NFormItem label="API Key">
        <NInput v-model:value="formApiKey" type="password" show-password-on="click" />
      </NFormItem>
      <NFormItem label="启用">
        <NSwitch v-model:value="formEnabled" />
      </NFormItem>
      <NFormItem label="关联项目">
        <NSelect
          v-model:value="formProjects"
          multiple
          clearable
          :options="projectOptions"
          placeholder="不选 = 对所有项目可用"
        />
      </NFormItem>
    </NForm>
    <template #footer>
      <NButton
        type="primary"
        :loading="saving"
        :disabled="editingId !== '' && !editorDetailReady"
        @click="save"
      >
        保存
      </NButton>
    </template>
  </NModal>
  <NModal
    v-model:show="trialOpen"
    preset="card"
    :title="trialRow === null ? '检索验证' : `检索验证 · ${trialRow.name}`"
    :style="{ width: TRIAL_MODAL_WIDTH }"
  >
    <NForm label-placement="top">
      <NFormItem :label="`数据集（最多 ${REMOTE_KNOWLEDGE_TRIAL_MAX_DATASETS} 个）`">
        <NSelect
          :value="trialDatasetIds"
          multiple
          filterable
          remote
          clearable
          :options="datasetOptions"
          :loading="datasetLoading"
          :clear-filter-after-select="false"
          placeholder="按完整名称筛选（精确匹配），下拉到底加载更多"
          @update:value="onDatasetSelectionChange"
          @search="onDatasetSearch"
          @scroll="onDatasetScroll"
        />
      </NFormItem>
      <NFormItem label="检索问题">
        <NInput
          v-model:value="trialQuery"
          type="textarea"
          :autosize="{ minRows: 2, maxRows: 5 }"
          placeholder="输入要验证的检索问题"
          @keydown.enter.ctrl.prevent="runTrialSearch"
        />
      </NFormItem>
      <div class="retrieval-group-title">检索参数（可选）</div>
      <div class="retrieval-group-hint">
        留空 = 代码缺省；持久化覆盖请在 Agent 知识绑定配置。不随 runtime 下发。
      </div>
      <div class="retrieval-grid">
        <NFormItem label="topK">
          <NInputNumber
            v-model:value="trialTopK"
            :min="1"
            :max="REMOTE_KNOWLEDGE_TOP_K_MAX"
            :precision="0"
            clearable
            :placeholder="`缺省 ${REMOTE_KNOWLEDGE_TOP_K_DEFAULT}`"
            style="width: 100%"
          />
        </NFormItem>
        <NFormItem label="相似度阈值">
          <NInputNumber
            v-model:value="trialSimilarityThreshold"
            :min="0"
            :max="1"
            :step="0.05"
            clearable
            :placeholder="`缺省 ${REMOTE_KNOWLEDGE_SIMILARITY_THRESHOLD_DEFAULT}`"
            style="width: 100%"
          />
        </NFormItem>
        <NFormItem label="单条截断（字符）">
          <NInputNumber
            v-model:value="trialResultMaxChars"
            :min="1"
            :max="REMOTE_KNOWLEDGE_RESULT_MAX_CHARS_MAX"
            :precision="0"
            clearable
            :placeholder="`缺省 ${REMOTE_KNOWLEDGE_RESULT_MAX_CHARS_DEFAULT}`"
            style="width: 100%"
          />
        </NFormItem>
        <NFormItem label="向量权重（RAGFlow）">
          <NInputNumber
            v-model:value="trialVectorWeight"
            :min="0"
            :max="1"
            :step="0.1"
            clearable
            :placeholder="`缺省 ${REMOTE_KNOWLEDGE_VECTOR_SIMILARITY_WEIGHT_DEFAULT}`"
            style="width: 100%"
          />
        </NFormItem>
      </div>
    </NForm>
    <NButton type="primary" :loading="trialSearching" @click="runTrialSearch">搜索</NButton>
    <div class="trial-result">
      <div v-if="trialError !== ''" class="trial-error">{{ trialError }}</div>
      <template v-else-if="trialDone">
        <div class="search-result-head">
          <div class="search-result-summary">
            <span class="search-hit-count">{{ trialHits.length }}</span>
            <span class="search-hit-label">条命中</span>
          </div>
        </div>
        <div v-if="trialHits.length === 0" class="trial-empty">无命中</div>
        <div v-else class="search-hit-list">
          <article v-for="(hit, index) in trialHits" :key="index" class="search-hit-card">
            <div class="search-hit-card-head">
              <span class="search-hit-rank">#{{ index + 1 }}</span>
              <div class="search-hit-card-meta">
                <span class="trial-hit-doc" :title="hit.documentName || '未知文档'">
                  {{ hit.documentName || '未知文档' }}
                </span>
                <div
                  v-if="trialHitScorePercent(hit) != null"
                  class="search-hit-score-wrap"
                >
                  <div
                    class="search-hit-score-bar"
                    :title="ragSearchScoreLabel(hit.score) ?? ''"
                  >
                    <div
                      class="search-hit-score-fill"
                      :style="{ width: `${trialHitScorePercent(hit)}%` }"
                    />
                  </div>
                  <span class="search-hit-score">{{ ragSearchScoreLabel(hit.score) }}</span>
                </div>
              </div>
            </div>
            <pre
              class="search-hit-content"
              :class="{ 'is-collapsed': !isHitExpanded(index) && trialHitNeedsExpand(hit.content) }"
              :style="
                !isHitExpanded(index) && trialHitNeedsExpand(hit.content)
                  ? { maxHeight: TRIAL_HIT_COLLAPSED_MAX_HEIGHT }
                  : undefined
              "
            >{{ hit.content }}</pre>
            <button
              v-if="trialHitNeedsExpand(hit.content)"
              type="button"
              class="search-hit-toggle"
              @click.stop="toggleHitExpanded(index)"
            >
              {{ isHitExpanded(index) ? '收起' : '展开全文' }}
            </button>
          </article>
        </div>
      </template>
    </div>
  </NModal>
</template>

<style scoped>
:deep(.remote-knowledge-table .n-data-table-th) {
  font-weight: 650;
}
:deep(.remote-knowledge-table .n-data-table-td) {
  vertical-align: middle;
}
.cell-center {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 28px;
}
.row-actions-center {
  justify-content: center;
  width: 100%;
  flex-wrap: nowrap;
}
.retrieval-group-title {
  margin-top: 4px;
  font-weight: 650;
}
.retrieval-group-hint {
  margin: 2px 0 10px;
  font-size: 12px;
  color: #8b909a;
}
.retrieval-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  column-gap: 16px;
}
.trial-result {
  margin-top: 16px;
}
.trial-error {
  color: #d03050;
}
.trial-empty {
  margin: 0;
  font-size: 13px;
  color: #8b909a;
}
.search-result-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 14px;
  padding-bottom: 12px;
  border-bottom: 1px solid #eef0f3;
}
.search-result-summary {
  display: flex;
  align-items: baseline;
  gap: 4px;
}
.search-hit-count {
  font-size: 22px;
  font-weight: 700;
  line-height: 1;
  color: var(--vc-text-strong);
  font-variant-numeric: tabular-nums;
}
.search-hit-label {
  font-size: 13px;
  font-weight: 600;
  color: #8b909a;
}
.search-hit-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.search-hit-card {
  overflow: hidden;
  background: #fff;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-control);
  box-shadow: 0 1px 2px rgba(67, 72, 91, 0.04);
}
.search-hit-card-head {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  padding: 10px 14px;
  background: #fafbfc;
  border-bottom: 1px solid #eef0f3;
}
.search-hit-rank {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 28px;
  height: 22px;
  padding: 0 6px;
  font-size: 11px;
  font-weight: 700;
  color: #5c6370;
  background: #eef0f3;
  border-radius: var(--vc-radius-dense);
  font-variant-numeric: tabular-nums;
}
.search-hit-card-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  flex: 1;
  min-width: 0;
}
.trial-hit-doc {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-text-strong, #333);
}
.search-hit-score-wrap {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 140px;
  flex: 1;
  max-width: 220px;
}
.search-hit-score-bar {
  flex: 1;
  height: 6px;
  background: #eef0f3;
  border-radius: var(--vc-radius-pill);
  overflow: hidden;
}
.search-hit-score-fill {
  height: 100%;
  background: linear-gradient(90deg, #7eb8f7 0%, var(--vc-accent, #2080f0) 100%);
  border-radius: var(--vc-radius-pill);
  transition: width 0.25s ease;
}
.search-hit-score {
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-accent-pressed);
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}
.search-hit-content {
  margin: 0;
  padding: 12px 14px 14px;
  font-family: inherit;
  font-size: 13px;
  line-height: 1.65;
  white-space: pre-wrap;
  word-break: break-word;
  color: var(--vc-text);
}
.search-hit-content.is-collapsed {
  overflow: hidden;
  position: relative;
}
.search-hit-content.is-collapsed::after {
  content: '';
  position: absolute;
  left: 0;
  right: 0;
  bottom: 0;
  height: 48px;
  background: linear-gradient(180deg, rgba(255, 255, 255, 0) 0%, #fff 100%);
  pointer-events: none;
}
.search-hit-toggle {
  margin: 0 14px 14px;
  padding: 0;
  border: none;
  background: none;
  font-size: 12px;
  font-weight: 600;
  color: var(--vc-accent-pressed);
  cursor: pointer;
}
.search-hit-toggle:hover {
  text-decoration: underline;
}
.projects-all {
  color: #8b909a;
}
.projects-preview {
  cursor: default;
}
</style>
