<script setup lang="ts">
import { useResizableTableColumns } from '@/composables/useResizableTableColumns'
import type { RagCorpusDetail } from '@/types/admin'
import { ragStatusLabel, ragStatusTagType } from '@/utils/ragStatus'
import { tableHeaderTip } from '@/utils/tableHeaderTip'
import { useAuthStore } from '@/stores/auth'
import { NDataTable, NTag, type DataTableColumns } from 'naive-ui'
import { computed, h, type VNode } from 'vue'

const TABLE_ID = 'corpus-list'
const COL_MIN_WIDTH = 72
const COL_WIDTH_KEY = 120
const COL_WIDTH_DISPLAY_NAME = 148
const COL_WIDTH_ORIGIN = 108
const COL_WIDTH_DOC_COUNT = 88
const COL_WIDTH_INDEX = 96
const COL_WIDTH_STALE = 88
const COL_WIDTH_ENABLED = 72
const COL_WIDTH_ACTIONS = 168

const props = defineProps<{
  rows: RagCorpusDetail[]
  loading: boolean
  rebuildingKeys: Record<string, boolean>
  selectedKey: string
  /** 窄屏时隐藏次要列 */
  compact?: boolean
}>()

const emit = defineEmits<{
  openDetail: [key: string]
  rebuild: [key: string]
}>()

const auth = useAuthStore()
const { colWidth, onColumnResize } = useResizableTableColumns(TABLE_ID)

function effectiveIndexStatus(row: RagCorpusDetail): string {
  if (props.rebuildingKeys[row.key] === true) {
    return 'BUILDING'
  }
  if (row.index != null && row.index.status !== '') {
    return row.index.status
  }
  return 'EMPTY'
}

function cellDash(): VNode {
  return h('span', { class: 'cell-dash' }, '—')
}

function cellCenter(content: VNode | string): VNode {
  return h('div', { class: 'cell-center' }, typeof content === 'string' ? content : [content])
}

function rowProps(row: RagCorpusDetail): Record<string, unknown> {
  const selected = row.key === props.selectedKey
  return {
    style: 'cursor: pointer',
    class: selected ? 'corpus-row-selected' : undefined,
    onClick: () => emit('openDetail', row.key),
  }
}

const COL_ALIGN = 'center' as const

const columns = computed<DataTableColumns<RagCorpusDetail>>(() => {
  const cols: DataTableColumns<RagCorpusDetail> = [
    {
      title: 'Key',
      key: 'key',
      width: colWidth('key', COL_WIDTH_KEY),
      minWidth: COL_MIN_WIDTH,
      resizable: true,
      align: 'left',
      titleAlign: 'left',
      ellipsis: { tooltip: true },
    },
    {
      title: '名称',
      key: 'displayName',
      width: colWidth('displayName', COL_WIDTH_DISPLAY_NAME),
      minWidth: COL_MIN_WIDTH,
      resizable: true,
      align: 'left',
      titleAlign: 'left',
      ellipsis: { tooltip: true },
    },
    {
      title: tableHeaderTip(
        '来源',
        '内置（BUNDLED）：产品自带的库，不可删除。自建（MANAGED）：在控制台新建的库，可删除。',
      ),
      key: 'origin',
      width: colWidth('origin', COL_WIDTH_ORIGIN),
      minWidth: COL_MIN_WIDTH,
      resizable: true,
      align: COL_ALIGN,
      titleAlign: COL_ALIGN,
      render: (row) =>
        cellCenter(
          h(
            NTag,
            { size: 'small', type: row.origin === 'BUNDLED' ? 'info' : 'success' },
            () => row.origin,
          ),
        ),
    },
    {
      title: '文档数',
      key: 'documentCount',
      width: colWidth('documentCount', COL_WIDTH_DOC_COUNT),
      minWidth: COL_MIN_WIDTH,
      resizable: true,
      align: COL_ALIGN,
      titleAlign: COL_ALIGN,
    },
    {
      title: '索引',
      key: 'indexStatus',
      width: colWidth('indexStatus', COL_WIDTH_INDEX),
      minWidth: COL_MIN_WIDTH,
      resizable: true,
      align: COL_ALIGN,
      titleAlign: COL_ALIGN,
      render: (row) => {
        const status = effectiveIndexStatus(row)
        return cellCenter(
          h(
            NTag,
            { size: 'small', type: ragStatusTagType(status), bordered: false },
            () => ragStatusLabel(status),
          ),
        )
      },
    },
  ]

  if (props.compact !== true) {
    cols.push(
      {
        title: tableHeaderTip(
          '待重建',
          '须手动重建索引的情况：① 修改了切块策略或过滤维度；② 语料文件已变更但尚未重建；③ 更换了系统 Embedding。显示「是」时仍可用旧向量检索，执行「重建」后索引才与当前配置一致。',
        ),
        key: 'indexStale',
        width: colWidth('indexStale', COL_WIDTH_STALE),
        minWidth: COL_MIN_WIDTH,
        resizable: true,
        align: COL_ALIGN,
        titleAlign: COL_ALIGN,
        render: (row) => {
          if (row.indexStale) {
            return cellCenter(h(NTag, { size: 'small', type: 'warning' }, () => '是'))
          }
          return cellCenter(cellDash())
        },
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
    )
  }

  cols.push({
    title: '操作',
    key: 'actions',
    width: colWidth('actions', COL_WIDTH_ACTIONS),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: COL_ALIGN,
    titleAlign: COL_ALIGN,
    render: (row) => {
      const rebuilding = props.rebuildingKeys[row.key] === true
      const canRebuild = auth.isAdminOrAbove && row.origin !== 'MANAGED'
      return cellCenter(
        h('div', { class: 'row-actions row-actions-center' }, [
          canRebuild
            ? h(
              'button',
              {
                type: 'button',
                class: ['row-act', 'row-act-accent', rebuilding ? 'row-act-busy' : ''],
                disabled: rebuilding,
                onClick: (event: MouseEvent) => {
                  event.stopPropagation()
                  emit('rebuild', row.key)
                },
              },
              rebuilding ? '重建中…' : '重建',
            )
            : null,
          h(
            'button',
            {
              type: 'button',
              class: 'row-act row-act-default',
              onClick: (event: MouseEvent) => {
                event.stopPropagation()
                emit('openDetail', row.key)
              },
            },
            '详情',
          ),
        ]),
      )
    },
  })

  return cols
})
</script>

<template>
  <NDataTable
    :columns="columns"
    :data="rows"
    :loading="loading"
    :bordered="false"
    :single-line="true"
    :row-props="rowProps"
    :on-unstable-column-resize="onColumnResize"
    class="corpus-table"
  />
</template>

<style scoped>
:deep(.corpus-table .n-data-table-th) {
  font-weight: 650;
}
:deep(.corpus-table .n-data-table-td) {
  vertical-align: middle;
}
:deep(.corpus-row-selected td) {
  background: var(--vc-accent-wash-md) !important;
}
:deep(.corpus-row-selected:hover td) {
  background: var(--vc-accent-wash-lg) !important;
}
.cell-center {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 28px;
}
.cell-dash {
  color: #8b909a;
}
.row-actions-center {
  justify-content: center;
  width: 100%;
}
</style>
