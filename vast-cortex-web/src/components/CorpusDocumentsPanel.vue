<script setup lang="ts">
import { apiErrorMessage } from '@/api/http'
import {
  deleteCorpusDocument,
  indexCorpusDocuments,
  indexPendingCorpusDocuments,
  listCorpusDocuments,
  parseCorpusDocuments,
  parsePendingCorpusDocuments,
  reindexAllCorpusDocuments,
  reparseCorpusDocument,
} from '@/api/rag'
import type { RagCorpusDocument, RagCorpusDocumentActionResult, RagCorpusDocumentStats } from '@/types/admin'
import {
  CORPUS_FILE_STATUSES,
  corpusFileStatusLabel,
  corpusFileStatusTagType,
  corpusHasProcessingDocuments,
} from '@/utils/ragStatus'
import { useAuthStore } from '@/stores/auth'
import {
  NAlert,
  NButton,
  NDataTable,
  NInput,
  NPagination,
  NSelect,
  NTag,
  useDialog,
  useMessage,
  useNotification,
  type DataTableColumns,
} from 'naive-ui'
import { computed, h, onBeforeUnmount, ref, watch, type VNode } from 'vue'

const DOCUMENTS_PAGE_SIZE = 20
const DOCUMENTS_POLL_INTERVAL_MS = 4000
const COL_MIN_WIDTH = 72
const COL_WIDTH_PATH = 280
const COL_WIDTH_STATUS = 108
const COL_WIDTH_SIZE = 88
const COL_WIDTH_CHUNKS = 72
const COL_WIDTH_UPDATED = 148
const COL_WIDTH_ACTIONS = 220

const props = defineProps<{
  corpusKey: string
  documentStats?: RagCorpusDocumentStats | null
}>()

const emit = defineEmits<{
  activity: []
  refreshDetail: []
}>()

const message = useMessage()
const notification = useNotification()
const dialog = useDialog()
const auth = useAuthStore()

const loading = ref(false)
const items = ref<RagCorpusDocument[]>([])
const total = ref(0)
const page = ref(1)
const pageSize = ref(DOCUMENTS_PAGE_SIZE)
const statusFilter = ref<string | null>(null)
const keyword = ref('')
const keywordDraft = ref('')
const localStats = ref<RagCorpusDocumentStats | null>(null)
const rowBusyIds = ref<Record<string, boolean>>({})
const batchBusy = ref(false)

let listPollTimer: number | null = null
let keywordDebounceTimer: number | null = null

const effectiveStats = computed((): RagCorpusDocumentStats | null => {
  if (localStats.value != null) {
    return localStats.value
  }
  return props.documentStats ?? null
})

const statusOptions = computed(() =>
  CORPUS_FILE_STATUSES.map((s) => ({
    label: corpusFileStatusLabel(s),
    value: s,
  })),
)

function onStatusFilterChange(): void {
  page.value = 1
  void loadDocuments()
}

const statsTags = computed(() => {
  const stats = effectiveStats.value
  if (stats == null || stats.byStatus == null) {
    return []
  }
  return CORPUS_FILE_STATUSES.filter((s) => (stats.byStatus[s] ?? 0) > 0).map((s) => ({
    status: s,
    count: stats.byStatus[s] ?? 0,
  }))
})

function cellCenter(content: VNode | string): VNode {
  return h('div', { class: 'cell-center' }, typeof content === 'string' ? content : [content])
}

function formatFileSize(bytes: number | null): string {
  if (bytes == null) {
    return '—'
  }
  if (bytes < 1024) {
    return `${bytes} B`
  }
  if (bytes < 1024 * 1024) {
    return `${(bytes / 1024).toFixed(1)} KB`
  }
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

function isRowProcessing(row: RagCorpusDocument): boolean {
  return row.status === 'PARSING' || row.status === 'INDEXING'
}

function itemsHaveProcessing(): boolean {
  return items.value.some(isRowProcessing)
}

function notifyActionResult(title: string, result: RagCorpusDocumentActionResult): void {
  const accepted = result.accepted.length
  if (accepted > 0) {
    message.success(`${title}：已受理 ${accepted} 个文件`)
  }
  if (result.skipped.length > 0) {
    const lines = result.skipped.map((s) => `${s.id}：${s.reason}`)
    notification.warning({
      title: `${title}：跳过 ${result.skipped.length} 个`,
      content: lines.join('\n'),
      duration: 8000,
      keepAliveOnHover: true,
    })
  }
  if (accepted === 0 && result.skipped.length === 0) {
    message.info(`${title}：没有可处理的文件`)
  }
}

function stopListPoll(): void {
  if (listPollTimer != null) {
    window.clearInterval(listPollTimer)
    listPollTimer = null
  }
}

function syncListPoll(): void {
  const statsProcessing = corpusHasProcessingDocuments(effectiveStats.value)
  if (!statsProcessing && !itemsHaveProcessing()) {
    stopListPoll()
    return
  }
  if (listPollTimer != null) {
    return
  }
  listPollTimer = window.setInterval(() => {
    void loadDocuments(true)
  }, DOCUMENTS_POLL_INTERVAL_MS)
}

async function loadDocuments(silent = false): Promise<void> {
  const key = props.corpusKey
  if (key === '') {
    items.value = []
    total.value = 0
    localStats.value = null
    return
  }
  if (!silent) {
    loading.value = true
  }
  try {
    const res = await listCorpusDocuments(key, {
      page: page.value,
      pageSize: pageSize.value,
      status: statusFilter.value === '' || statusFilter.value == null ? undefined : statusFilter.value,
      keyword: keyword.value.trim() === '' ? undefined : keyword.value.trim(),
    })
    items.value = res.items ?? []
    total.value = res.total
    page.value = res.page
    pageSize.value = res.pageSize
    localStats.value = res.documentStats
    if (corpusHasProcessingDocuments(res.documentStats)) {
      emit('activity')
    }
    syncListPoll()
  } catch (err) {
    if (!silent) {
      message.error(apiErrorMessage(err, '加载语料文件失败'))
    }
  } finally {
    if (!silent) {
      loading.value = false
    }
  }
}

function onKeywordInput(): void {
  if (keywordDebounceTimer != null) {
    window.clearTimeout(keywordDebounceTimer)
  }
  keywordDebounceTimer = window.setTimeout(() => {
    keyword.value = keywordDraft.value
    page.value = 1
    void loadDocuments()
  }, 300)
}

async function runBatch(action: () => Promise<RagCorpusDocumentActionResult>, title: string): Promise<void> {
  if (props.corpusKey === '' || batchBusy.value) {
    return
  }
  batchBusy.value = true
  try {
    const result = await action()
    notifyActionResult(title, result)
    emit('activity')
    emit('refreshDetail')
    await loadDocuments()
  } catch (err) {
    message.error(apiErrorMessage(err, `${title}失败`))
  } finally {
    batchBusy.value = false
  }
}

/** 全部重新入库：后端入队后返回空 accepted，不能走「没有可处理的文件」提示 */
async function runReindexAll(): Promise<void> {
  if (props.corpusKey === '' || batchBusy.value) {
    return
  }
  batchBusy.value = true
  try {
    await reindexAllCorpusDocuments(props.corpusKey)
    message.success('全部重新入库：已提交')
    emit('activity')
    emit('refreshDetail')
    await loadDocuments()
  } catch (err) {
    message.error(apiErrorMessage(err, '全部重新入库失败'))
  } finally {
    batchBusy.value = false
  }
}

async function runRowAction(
  id: string,
  action: () => Promise<RagCorpusDocumentActionResult | void>,
  title: string,
): Promise<void> {
  if (props.corpusKey === '' || rowBusyIds.value[id] === true) {
    return
  }
  rowBusyIds.value = { ...rowBusyIds.value, [id]: true }
  try {
    const result = await action()
    if (result != null && 'accepted' in result) {
      notifyActionResult(title, result)
    } else {
      message.success(title)
    }
    emit('activity')
    emit('refreshDetail')
    await loadDocuments()
  } catch (err) {
    message.error(apiErrorMessage(err, `${title}失败`))
  } finally {
    const next = { ...rowBusyIds.value }
    delete next[id]
    rowBusyIds.value = next
  }
}

function confirmDelete(row: RagCorpusDocument): void {
  dialog.warning({
    title: '删除语料文件',
    content: `确定删除 ${row.relativePath}？文件与索引条目将被移除。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: () => {
      void runRowAction(row.id, () => deleteCorpusDocument(props.corpusKey, row.id), '已删除')
    },
  })
}

const columns = computed((): DataTableColumns<RagCorpusDocument> => {
  const admin = auth.isAdminOrAbove
  return [
    {
      title: '路径',
      key: 'relativePath',
      minWidth: COL_WIDTH_PATH,
      ellipsis: { tooltip: true },
    },
    {
      title: '状态',
      key: 'status',
      width: COL_WIDTH_STATUS,
      minWidth: COL_MIN_WIDTH,
      render: (row) =>
        cellCenter(
          h(
            NTag,
            { size: 'small', type: corpusFileStatusTagType(row.status), bordered: false },
            () => corpusFileStatusLabel(row.status),
          ),
        ),
    },
    {
      title: '大小',
      key: 'fileSize',
      width: COL_WIDTH_SIZE,
      minWidth: COL_MIN_WIDTH,
      render: (row) => formatFileSize(row.fileSize),
    },
    {
      title: '切块',
      key: 'chunkCount',
      width: COL_WIDTH_CHUNKS,
      minWidth: COL_MIN_WIDTH,
      render: (row) => (row.chunkCount == null ? '—' : String(row.chunkCount)),
    },
    {
      title: '更新时间',
      key: 'updatedAt',
      width: COL_WIDTH_UPDATED,
      minWidth: COL_MIN_WIDTH,
      ellipsis: { tooltip: true },
    },
    {
      title: '错误',
      key: 'errorMessage',
      minWidth: 120,
      ellipsis: { tooltip: true },
      render: (row) => (row.errorMessage === '' ? '—' : row.errorMessage),
    },
    {
      title: '操作',
      key: 'actions',
      width: COL_WIDTH_ACTIONS,
      minWidth: COL_MIN_WIDTH,
      render: (row) => {
        const busy = rowBusyIds.value[row.id] === true || isRowProcessing(row)
        // 与后端 CorpusDocumentStatus.PARSE_FROM / REPARSE_FROM / INDEX_FROM 对齐
        const canParse = row.status === 'UPLOADED' || row.status === 'ERROR_PARSING'
        const canReparse =
          row.status === 'PARSED' ||
          row.status === 'INDEXED' ||
          row.status === 'ERROR_INDEXING' ||
          row.status === 'ERROR_PARSING'
        const canIndex =
          row.status === 'PARSED' || row.status === 'ERROR_INDEXING' || row.status === 'INDEXED'
        const acts: VNode[] = []
        if (!admin) {
          return cellCenter('—')
        }
        if (canParse) {
          acts.push(
            h(
              'button',
              {
                type: 'button',
                class: ['row-act', 'row-act-accent', busy ? 'row-act-busy' : ''],
                disabled: busy,
                onClick: () => {
                  void runRowAction(
                    row.id,
                    () => parseCorpusDocuments(props.corpusKey, [row.id]),
                    '解析',
                  )
                },
              },
              '解析',
            ),
          )
        }
        if (canReparse) {
          acts.push(
            h(
              'button',
              {
                type: 'button',
                class: ['row-act', 'row-act-default', busy ? 'row-act-busy' : ''],
                disabled: busy,
                onClick: () => {
                  void runRowAction(row.id, () => reparseCorpusDocument(props.corpusKey, row.id), '重新解析')
                },
              },
              '重解析',
            ),
          )
        }
        if (canIndex) {
          acts.push(
            h(
              'button',
              {
                type: 'button',
                class: ['row-act', 'row-act-accent', busy ? 'row-act-busy' : ''],
                disabled: busy,
                onClick: () => {
                  void runRowAction(
                    row.id,
                    () => indexCorpusDocuments(props.corpusKey, [row.id]),
                    '入库',
                  )
                },
              },
              '入库',
            ),
          )
        }
        acts.push(
          h(
            'button',
            {
              type: 'button',
              class: ['row-act', 'row-act-danger', busy ? 'row-act-busy' : ''],
              disabled: busy,
              onClick: () => confirmDelete(row),
            },
            '删除',
          ),
        )
        return cellCenter(h('div', { class: 'row-actions row-actions-center' }, acts))
      },
    },
  ]
})

watch(
  () => props.corpusKey,
  () => {
    page.value = 1
    statusFilter.value = null
    keyword.value = ''
    keywordDraft.value = ''
    localStats.value = null
    stopListPoll()
    void loadDocuments()
  },
  { immediate: true },
)

watch(
  () => props.documentStats,
  () => {
    syncListPoll()
  },
)

onBeforeUnmount(() => {
  stopListPoll()
  if (keywordDebounceTimer != null) {
    window.clearTimeout(keywordDebounceTimer)
  }
})

defineExpose({
  reload: () => loadDocuments(),
})
</script>

<template>
  <section class="documents-panel">
    <div class="toolbar">
      <div class="toolbar-filters">
        <NSelect
          v-model:value="statusFilter"
          :options="statusOptions"
          clearable
          placeholder="状态"
          class="filter-status"
          @update:value="onStatusFilterChange"
        />
        <NInput
          v-model:value="keywordDraft"
          clearable
          placeholder="路径关键字"
          class="filter-keyword"
          @update:value="onKeywordInput"
        />
      </div>
      <div v-if="auth.isAdminOrAbove" class="toolbar-batch">
        <NButton size="small" :loading="batchBusy" @click="runBatch(() => parsePendingCorpusDocuments(corpusKey), '解析待处理')">
          解析待处理
        </NButton>
        <NButton size="small" :loading="batchBusy" @click="runBatch(() => indexPendingCorpusDocuments(corpusKey), '入库待处理')">
          入库待处理
        </NButton>
        <NButton
          size="small"
          type="warning"
          secondary
          :loading="batchBusy"
          @click="runReindexAll"
        >
          全部重新入库
        </NButton>
      </div>
    </div>

    <div v-if="statsTags.length > 0" class="stats-tags">
      <NTag
        v-for="tag in statsTags"
        :key="tag.status"
        size="small"
        :type="corpusFileStatusTagType(tag.status)"
        :bordered="false"
      >
        {{ corpusFileStatusLabel(tag.status) }} {{ tag.count }}
      </NTag>
      <span v-if="effectiveStats != null" class="stats-pending">
        待解析 {{ effectiveStats.pending }} / 共 {{ effectiveStats.total }}
      </span>
    </div>

    <NAlert v-if="!auth.isAdminOrAbove" type="info" :bordered="false" class="tip-alert">
      仅管理员可解析、入库或删除文件；当前账号可浏览列表。
    </NAlert>

    <NDataTable
      :columns="columns"
      :data="items"
      :loading="loading"
      :bordered="false"
      :single-line="false"
      :row-key="(row) => row.id"
      class="documents-table"
    />

    <div v-if="total > 0" class="pager">
      <NPagination
        v-model:page="page"
        v-model:page-size="pageSize"
        :item-count="total"
        :page-sizes="[10, 20, 50]"
        show-size-picker
        @update:page="() => loadDocuments()"
        @update:page-size="() => { page = 1; loadDocuments() }"
      />
    </div>
  </section>
</template>

<style scoped>
.documents-panel {
  width: 100%;
  min-width: 0;
}
.toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}
.toolbar-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  flex: 1;
  min-width: 200px;
}
.filter-status {
  width: 160px;
}
.filter-keyword {
  width: min(280px, 100%);
  flex: 1;
}
.toolbar-batch {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}
.stats-tags {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px;
  margin-bottom: 12px;
}
.stats-pending {
  font-size: 12px;
  color: #8b909a;
}
.tip-alert {
  margin-bottom: 12px;
}
.pager {
  display: flex;
  justify-content: flex-end;
  margin-top: 12px;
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
  flex-wrap: wrap;
}
</style>