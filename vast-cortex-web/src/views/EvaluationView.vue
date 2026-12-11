<script setup lang="ts">
import { listApiKeys } from '@/api/apiKeys'
import {
  createEvaluation,
  deleteEvaluation,
  getEvaluation,
  listEvaluation,
  refreshEvaluationProbe,
  updateEvaluation,
  type EvaluationItem,
} from '@/api/evaluation'
import DashboardPage from '@/components/DashboardPage.vue'
import DashboardPanel from '@/components/DashboardPanel.vue'
import { useResizableTableColumns } from '@/composables/useResizableTableColumns'
import {
  PROBE_REFRESH_ACTION_LABEL,
  PROBE_REFRESH_DONE_MESSAGE,
  PROBE_REFRESH_TIMEOUT_MESSAGE,
  PROBE_REFRESH_TRIGGERED_MESSAGE,
} from '@/constants/probe'
import { renderProbeExpand } from '@/utils/probeDisplay'
import { renderProjectAnnotationCell } from '@/utils/projectAnnotationDisplay'
import { waitForLastProbeAtChange } from '@/utils/probeRefresh'
import { Plus } from '@vicons/tabler'
import {
  NButton,
  NDataTable,
  NIcon,
  NForm,
  NFormItem,
  NInput,
  NModal,
  NSelect,
  NSwitch,
  NTag,
  useDialog,
  useMessage,
  type DataTableColumns,
  type SelectOption,
} from 'naive-ui'
import { computed, h, onMounted, ref, type VNode } from 'vue'

const LANGFUSE_TYPE = 'langfuse'
const TABLE_ID = 'evaluation'
const COL_MIN_WIDTH = 72
const COL_WIDTH_NAME = 148
const COL_WIDTH_TYPE = 108
const COL_WIDTH_BASE_URL = 200
const COL_WIDTH_PROJECTS = 140
const COL_WIDTH_ENABLED = 72
const COL_WIDTH_ACTIONS = 248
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
const dialog = useDialog()

const items = ref<EvaluationItem[]>([])
const loading = ref(false)
const editorOpen = ref(false)
const saving = ref(false)
const editingId = ref('')
const expandedRowKeys = ref<string[]>([])
const projectOptions = ref<SelectOption[]>([])

const formName = ref('')
const formBaseUrl = ref('')
const formPublicKey = ref('')
const formSecretKey = ref('')
const formEnabled = ref(true)
const formProjects = ref<string[]>([])
const probingId = ref('')

const columns = computed<DataTableColumns<EvaluationItem>>(() => [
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
    render: (row) => renderProjectAnnotationCell(row.projects, '—'),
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
          h(
            'button',
            {
              type: 'button',
              class: 'row-act row-act-default',
              onClick: () => {
                void openEdit(row)
              },
            },
            '编辑',
          ),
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
          h(
            'button',
            {
              type: 'button',
              class: 'row-act row-act-danger',
              onClick: () => confirmDelete(row),
            },
            '删除',
          ),
        ]),
      ),
  },
])

async function loadProjectOptions(): Promise<void> {
  try {
    const keys = await listApiKeys()
    const options: SelectOption[] = []
    for (const key of keys) {
      options.push({ label: key.name, value: key.name })
    }
    projectOptions.value = options
  } catch (err) {
    message.error(err instanceof Error ? err.message : '加载 API Key 项目失败')
  }
}

async function load(): Promise<void> {
  loading.value = true
  try {
    items.value = await listEvaluation()
    syncExpandedRowKeys()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '加载评测系统失败')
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
  formPublicKey.value = ''
  formSecretKey.value = ''
  formEnabled.value = true
  formProjects.value = []
  editorOpen.value = true
  void loadProjectOptions()
}

async function openEdit(row: EvaluationItem): Promise<void> {
  editingId.value = row.id
  formName.value = row.name
  formBaseUrl.value = row.baseUrl
  formPublicKey.value = row.publicKey ?? ''
  formSecretKey.value = ''
  formEnabled.value = row.enabled
  formProjects.value = [...(row.projects ?? [])]
  editorOpen.value = true
  void loadProjectOptions()
  try {
    const detail = await getEvaluation(row.id)
    formPublicKey.value = detail.publicKey ?? ''
    formSecretKey.value = detail.secretKey ?? ''
    formProjects.value = [...(detail.projects ?? [])]
  } catch (err) {
    message.error(err instanceof Error ? err.message : '读取连接失败')
  }
}

async function refreshProbe(row: EvaluationItem): Promise<void> {
  if (probingId.value !== '') {
    return
  }
  probingId.value = row.id
  const previousLastProbeAt = row.lastProbeAt
  try {
    await refreshEvaluationProbe(row.id)
    message.success(PROBE_REFRESH_TRIGGERED_MESSAGE)
    const outcome = await waitForLastProbeAtChange(previousLastProbeAt, async () => {
      const detail = await getEvaluation(row.id)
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
  if (editingId.value === '' && formSecretKey.value.trim() === '') {
    message.warning('Secret Key 不能为空')
    return
  }
  saving.value = true
  try {
    const body = {
      name: formName.value.trim(),
      type: LANGFUSE_TYPE,
      baseUrl: formBaseUrl.value.trim(),
      publicKey: formPublicKey.value.trim(),
      secretKey: formSecretKey.value,
      enabled: formEnabled.value,
      projects: [...formProjects.value],
    }
    if (editingId.value === '') {
      await createEvaluation(body)
    } else {
      await updateEvaluation(editingId.value, body)
    }
    editorOpen.value = false
    await load()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    saving.value = false
  }
}

function confirmDelete(row: EvaluationItem): void {
  dialog.warning({
    title: '删除评测系统',
    content: `确认删除「${row.name}」？`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: () => {
      void deleteEvaluation(row.id)
        .then(() => load())
        .catch((err: unknown) => {
          message.error(err instanceof Error ? err.message : '删除失败')
        })
    },
  })
}

onMounted(() => {
  void load()
})
</script>

<template>
  <DashboardPage title="评测系统" description="配置评测与观测平台，用于分析 Agents/Chatbots 的运行质量。">
    <template #actions>
      <NButton type="primary" @click="openCreate"><template #icon><NIcon :component="Plus" /></template>新增</NButton>
    </template>
    <DashboardPanel :padded="false">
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
        class="evaluation-table"
      />
    </DashboardPanel>
    <NModal
      v-model:show="editorOpen"
      preset="card"
      :title="editingId === '' ? '新增评测系统' : '编辑评测系统'"
      style="width: 520px"
    >
      <NForm label-placement="top">
        <NFormItem label="名称">
          <NInput v-model:value="formName" />
        </NFormItem>
        <NFormItem label="地址">
          <NInput v-model:value="formBaseUrl" placeholder="https://langfuse.example" />
        </NFormItem>
        <NFormItem label="类型">
          <NInput :value="LANGFUSE_TYPE" disabled />
        </NFormItem>
        <NFormItem label="关联项目">
          <NSelect
            v-model:value="formProjects"
            multiple
            filterable
            :options="projectOptions"
            placeholder="选择 API Key 项目名"
          />
        </NFormItem>
        <NFormItem label="Public Key">
          <NInput v-model:value="formPublicKey" />
        </NFormItem>
        <NFormItem label="Secret Key">
          <NInput v-model:value="formSecretKey" type="password" show-password-on="click" />
        </NFormItem>
        <NFormItem label="启用">
          <NSwitch v-model:value="formEnabled" />
        </NFormItem>
      </NForm>
      <template #footer>
        <NButton type="primary" :loading="saving" @click="save">保存</NButton>
      </template>
    </NModal>
  </DashboardPage>
</template>

<style scoped>
:deep(.evaluation-table .n-data-table-th) {
  font-weight: 650;
}
:deep(.evaluation-table .n-data-table-td) {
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
.projects-all {
  color: #8b909a;
}
.projects-preview {
  cursor: default;
}
</style>
