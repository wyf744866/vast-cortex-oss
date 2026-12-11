<script setup lang="ts">
import { listApiKeys } from '@/api/apiKeys'
import {
  createRemoteMcp,
  deleteRemoteMcp,
  getRemoteMcp,
  listRemoteMcp,
  refreshRemoteMcpProbe,
  saveRemoteMcpProjects,
  updateRemoteMcp,
  type RemoteMcpItem,
} from '@/api/remoteMcp'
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
import { useAuthStore } from '@/stores/auth'
import { Plus } from '@vicons/tabler'
import {
  NButton,
  NDataTable,
  NIcon,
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
import { computed, h, onMounted, ref, type VNode } from 'vue'

const DEFAULT_TIMEOUT_SECONDS = 60
const TABLE_ID = 'remote-mcp'
const COL_MIN_WIDTH = 72
const COL_WIDTH_NAME = 140
const COL_WIDTH_DESCRIPTION = 180
const COL_WIDTH_URL = 220
const COL_WIDTH_PROJECTS = 160
const COL_WIDTH_TRANSPORT = 88
const COL_WIDTH_ENABLED = 72
/** 编辑/项目 + 刷新探活 + 删除 单行所需宽度（SA 无单独「项目」） */
const COL_WIDTH_ACTIONS = 240
const COL_ALIGN = 'center' as const
const DESCRIPTION_PLACEHOLDER = '例如：数据库沙箱 SQL 执行'
const PROJECTS_ALL_AVAILABLE_LABEL = '所有项目可用'
const TABLE_SCROLL_X =
  COL_WIDTH_NAME +
  COL_WIDTH_DESCRIPTION +
  COL_WIDTH_URL +
  COL_WIDTH_PROJECTS +
  COL_WIDTH_TRANSPORT +
  COL_WIDTH_ENABLED +
  COL_WIDTH_ACTIONS

const { colWidth, onColumnResize } = useResizableTableColumns(TABLE_ID)

function cellCenter(content: VNode | string): VNode {
  return h('div', { class: 'cell-center' }, typeof content === 'string' ? content : [content])
}

function cellDash(): VNode {
  return h('span', { class: 'cell-dash' }, '—')
}

const message = useMessage()
const dialog = useDialog()
const auth = useAuthStore()

const items = ref<RemoteMcpItem[]>([])
const loading = ref(false)
const editorOpen = ref(false)
const projectsOpen = ref(false)
const projectsTargetId = ref('')
const projectsTargetName = ref('')
const saving = ref(false)
const editingId = ref('')
const expandedRowKeys = ref<string[]>([])
const formName = ref('')
const formDescription = ref('')
const formEndpoint = ref('')
const formProtocol = ref('http')
const formEnabled = ref(true)
const formTimeout = ref(DEFAULT_TIMEOUT_SECONDS)
const formHeaders = ref('')
const formApiKey = ref('')
const formProjects = ref<string[]>([])
const projectOptions = ref<{ label: string; value: string }[]>([])
const probingId = ref('')

const protocolOptions = [
  { label: 'http', value: 'http' },
  { label: 'sse', value: 'sse' },
]

const columns = computed<DataTableColumns<RemoteMcpItem>>(() => [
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
    title: '说明',
    key: 'description',
    // 无固定 width：宽屏占满剩余空间；拖拽后写入缓存
    width: colWidth('description'),
    minWidth: COL_WIDTH_DESCRIPTION,
    resizable: true,
    align: 'left',
    titleAlign: 'left',
    ellipsis: { tooltip: true },
    render: (row) => {
      if (row.description == null || row.description === '') {
        return cellDash()
      }
      return row.description
    },
  },
  {
    title: '地址',
    key: 'url',
    width: colWidth('url', COL_WIDTH_URL),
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
    render: (row) => renderProjectAnnotationCell(row.projects, PROJECTS_ALL_AVAILABLE_LABEL),
  },
  {
    title: '传输',
    key: 'transport',
    width: colWidth('transport', COL_WIDTH_TRANSPORT),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: COL_ALIGN,
    titleAlign: COL_ALIGN,
    render: (row) =>
      cellCenter(h(NTag, { size: 'small', type: 'info', bordered: false }, () => row.transport)),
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
    width: Math.max(colWidth('actions', COL_WIDTH_ACTIONS) ?? COL_WIDTH_ACTIONS, COL_WIDTH_ACTIONS),
    minWidth: COL_WIDTH_ACTIONS,
    resizable: true,
    align: COL_ALIGN,
    titleAlign: COL_ALIGN,
    render: (row) =>
      cellCenter(
        h('div', { class: 'row-actions row-actions-center' }, [
          // admin 不能改 MCP 本体，单独入口绑项目；SA 走「编辑」即可
          auth.isAdminOrAbove && !auth.isSuperadmin
            ? h(
              'button',
              {
                type: 'button',
                class: 'row-act row-act-default',
                onClick: () => openProjects(row),
              },
              '项目',
            )
            : null,
          auth.isSuperadmin
            ? h(
              'button',
              {
                type: 'button',
                class: 'row-act row-act-default',
                onClick: () => openEdit(row),
              },
              '编辑',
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
          auth.isSuperadmin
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
    items.value = await listRemoteMcp()
    syncExpandedRowKeys()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '加载 MCP 失败')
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
  formDescription.value = ''
  formEndpoint.value = ''
  formProtocol.value = 'http'
  formEnabled.value = true
  formTimeout.value = DEFAULT_TIMEOUT_SECONDS
  formHeaders.value = ''
  formApiKey.value = ''
  formProjects.value = []
  editorOpen.value = true
}

function openEdit(row: RemoteMcpItem): void {
  editingId.value = row.id
  formName.value = row.name
  formDescription.value = row.description ?? ''
  formEndpoint.value = row.url
  formProtocol.value = row.transport
  formEnabled.value = row.enabled
  formTimeout.value = row.timeout
  formHeaders.value = row.headers ?? ''
  formApiKey.value = row.apiKey ?? ''
  formProjects.value = [...(row.projects ?? [])]
  editorOpen.value = true
}

/** admin+ 可改项目绑定；MCP 登记本体仍仅 SA 可写。 */
function openProjects(row: RemoteMcpItem): void {
  projectsTargetId.value = row.id
  projectsTargetName.value = row.name
  formProjects.value = [...(row.projects ?? [])]
  projectsOpen.value = true
}

async function saveProjectsOnly(): Promise<void> {
  if (projectsTargetId.value === '') {
    return
  }
  saving.value = true
  try {
    await saveRemoteMcpProjects(projectsTargetId.value, formProjects.value)
    projectsOpen.value = false
    await load()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '项目关联保存失败')
  } finally {
    saving.value = false
  }
}

async function refreshProbe(row: RemoteMcpItem): Promise<void> {
  if (probingId.value !== '') {
    return
  }
  probingId.value = row.id
  const previousLastProbeAt = row.lastProbeAt
  try {
    await refreshRemoteMcpProbe(row.id)
    message.success(PROBE_REFRESH_TRIGGERED_MESSAGE)
    const outcome = await waitForLastProbeAtChange(previousLastProbeAt, async () => {
      const detail = await getRemoteMcp(row.id)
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
  if (formName.value.trim() === '' || formEndpoint.value.trim() === '') {
    message.warning('名称和服务地址不能为空')
    return
  }
  saving.value = true
  try {
    const body = {
      name: formName.value.trim(),
      description: formDescription.value.trim(),
      endpoint: formEndpoint.value.trim(),
      protocol: formProtocol.value,
      status: formEnabled.value ? 'enabled' : 'disabled',
      timeout: formTimeout.value,
      headers: formHeaders.value,
      apiKey: formApiKey.value,
    }
    let savedId = editingId.value
    if (editingId.value === '') {
      const created = await createRemoteMcp(body)
      savedId = created.id
    } else {
      await updateRemoteMcp(editingId.value, body)
    }
    // 项目关联独立提交：失败只提示，不回滚登记保存
    if (savedId !== '') {
      try {
        await saveRemoteMcpProjects(savedId, formProjects.value)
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

function confirmDelete(row: RemoteMcpItem): void {
  dialog.warning({
    title: '删除 MCP',
    content: `确认删除「${row.name}」？`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: () => {
      void deleteRemoteMcp(row.id)
        .then(() => load())
        .catch((err: unknown) => {
          message.error(err instanceof Error ? err.message : '删除失败')
        })
    },
  })
}

onMounted(() => {
  void load()
  // 项目下拉数据源（项目 ≡ API Key）；失败不阻塞主列表
  void listApiKeys().then((rows) => {
    projectOptions.value = rows.map((row) => ({ label: row.name, value: row.name }))
  }).catch(() => undefined)
})
</script>

<template>
  <DashboardPage
    title="MCP"
    :description="auth.isSuperadmin
      ? '管理可供 Agents/Chatbots 调用的远程工具服务。'
      : '查看可供 Agents/Chatbots 调用的远程工具服务（只读）。'"
  >
    <template #actions>
      <NButton v-if="auth.isSuperadmin" type="primary" @click="openCreate"><template #icon><NIcon :component="Plus" /></template>新增</NButton>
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
        class="mcp-table"
      />
    </DashboardPanel>
    <NModal v-model:show="editorOpen" preset="card" :title="editingId === '' ? '新增 MCP' : '编辑 MCP'" style="width: 520px">
      <NForm label-placement="top">
        <NFormItem label="名称">
          <NInput v-model:value="formName" />
        </NFormItem>
        <NFormItem label="说明">
          <NInput
            v-model:value="formDescription"
            type="textarea"
            :rows="2"
            :placeholder="DESCRIPTION_PLACEHOLDER"
          />
        </NFormItem>
        <NFormItem label="服务地址">
          <div class="field-with-hint">
            <NInput v-model:value="formEndpoint" placeholder="http://host:port" />
            <p class="field-hint">填写根地址，例如 http://host:port，无需添加后缀 /mcp</p>
          </div>
        </NFormItem>
        <NFormItem label="传输">
          <NSelect v-model:value="formProtocol" :options="protocolOptions" />
        </NFormItem>
        <NFormItem label="超时（秒）">
          <NInputNumber v-model:value="formTimeout" :min="1" />
        </NFormItem>
        <NFormItem label="Headers（可选）">
          <NInput v-model:value="formHeaders" type="textarea" placeholder="可空" />
        </NFormItem>
        <NFormItem label="API Key（可选）">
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
        <NButton type="primary" :loading="saving" @click="save">保存</NButton>
      </template>
    </NModal>
    <NModal
      v-model:show="projectsOpen"
      preset="card"
      :title="`关联项目 · ${projectsTargetName}`"
      style="width: 480px"
    >
      <NForm label-placement="top">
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
        <NButton @click="projectsOpen = false">取消</NButton>
        <NButton type="primary" :loading="saving" @click="saveProjectsOnly">保存</NButton>
      </template>
    </NModal>
  </DashboardPage>
</template>

<style scoped>
.field-with-hint {
  width: 100%;
}

.field-hint {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.4;
  color: #8b909a;
}

:deep(.mcp-table .n-data-table-th) {
  font-weight: 650;
}
:deep(.mcp-table .n-data-table-td) {
  vertical-align: middle;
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
  flex-wrap: nowrap;
}
.projects-all {
  color: #8b909a;
}
.projects-preview {
  cursor: default;
}
</style>
