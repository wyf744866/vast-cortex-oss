<script setup lang="ts">
import { ApiError, apiErrorMessage } from '@/api/http'
import { listCorpora } from '@/api/rag'
import {
  confirmSkillInstall,
  deleteSkill,
  discardSkillInstall,
  listSkillBoundTools,
  listSkills,
  prepareSkillCompose,
  prepareSkillUpload,
  setSkillEnabled,
  type SkillInstallPrepareResult,
} from '@/api/skills'
import DashboardPage from '@/components/DashboardPage.vue'
import DashboardPanel from '@/components/DashboardPanel.vue'
import type { SkillView } from '@/types/admin'
import { useResizableTableColumns } from '@/composables/useResizableTableColumns'
import { useAuthStore } from '@/stores/auth'
import { tableHeaderTip } from '@/utils/tableHeaderTip'
import { Plus, Upload } from '@vicons/tabler'
import {
  NButton,
  NDataTable,
  NDynamicTags,
  NForm,
  NFormItem,
  NIcon,
  NInput,
  NModal,
  NSelect,
  NSpace,
  NSwitch,
  NTag,
  useDialog,
  useMessage,
  type DataTableColumns,
  type SelectOption,
} from 'naive-ui'
import { computed, h, onMounted, ref, type VNode } from 'vue'
import { RouterLink } from 'vue-router'

const CAPABILITY_OPTIONS: SelectOption[] = [
  { label: '只读', value: 'read' },
  { label: '可写', value: 'write' },
]

const TABLE_ID = 'skill-list'
const COL_ALIGN = 'center' as const
const COL_MIN_WIDTH = 72
const COL_WIDTH_NAME = 148
const COL_WIDTH_DESCRIPTION = 360
const COL_WIDTH_SOURCE = 110
const COL_WIDTH_KNOWLEDGE = 180
const COL_WIDTH_ENABLED = 100
const COL_WIDTH_ACTIONS = 132

const { colWidth, onColumnResize } = useResizableTableColumns(TABLE_ID)

function cellDash(): VNode {
  return h('span', { class: 'cell-dash' }, '—')
}

function cellCenter(content: VNode | string): VNode {
  return h('div', { class: 'cell-center' }, typeof content === 'string' ? content : [content])
}

function readStringList(metadata: Record<string, unknown> | undefined, key: string): string[] {
  if (metadata == null) {
    return []
  }
  const raw = metadata[key]
  if (!Array.isArray(raw)) {
    return []
  }
  const out: string[] = []
  for (const item of raw) {
    if (typeof item === 'string' && item !== '') {
      out.push(item)
    }
  }
  return out
}

const message = useMessage()
const dialog = useDialog()
const auth = useAuthStore()
const rows = ref<SkillView[]>([])
const loading = ref(false)
const busy = ref(false)

const confirmOpen = ref(false)
const draft = ref<SkillInstallPrepareResult | null>(null)
const confirmMaxCapability = ref('read')

function openConfirm(result: SkillInstallPrepareResult): void {
  draft.value = result
  const fromDraft = result.metadata?.maxCapability
  confirmMaxCapability.value =
    typeof fromDraft === 'string' && fromDraft.trim() !== '' ? fromDraft.trim() : 'read'
  confirmOpen.value = true
}

const composeOpen = ref(false)
const composeName = ref('')
const composeDescription = ref('')
const composeBody = ref('')
const composeMaxCapability = ref('read')
const composeRequiredTools = ref<string[]>([])
const composeKnowledgeCorpora = ref<string[]>([])
const boundToolOptions = ref<SelectOption[]>([])
const corpusOptions = ref<SelectOption[]>([])
const composeOptionsLoaded = ref(false)
const composeOptionsLoading = ref(false)
const fileInputRef = ref<HTMLInputElement | null>(null)

const availableBoundToolOptions = computed(() =>
  boundToolOptions.value.filter((opt) => !composeRequiredTools.value.includes(String(opt.value))),
)

const availableCorpusOptions = computed(() =>
  corpusOptions.value.filter((opt) => !composeKnowledgeCorpora.value.includes(String(opt.value))),
)

async function ensureComposeOptions(): Promise<void> {
  if (composeOptionsLoaded.value || composeOptionsLoading.value) {
    return
  }
  composeOptionsLoading.value = true
  try {
    const [tools, corpora] = await Promise.all([listSkillBoundTools(), listCorpora()])
    boundToolOptions.value = tools.map((t) => ({
      label: t.name,
      value: t.name,
    }))
    corpusOptions.value = corpora
      .filter((c) => c.enabled)
      .map((c) => ({
        label: c.displayName ? `${c.key} · ${c.displayName}` : c.key,
        value: c.key,
      }))
    composeOptionsLoaded.value = true
  } catch (err) {
    message.error(apiErrorMessage(err, '加载绑定选项失败'))
  } finally {
    composeOptionsLoading.value = false
  }
}

async function load(): Promise<void> {
  loading.value = true
  try {
    rows.value = await listSkills()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '加载 Skill 失败')
  } finally {
    loading.value = false
  }
}

async function onToggle(row: SkillView, enabled: boolean): Promise<void> {
  if (row.source === 'bundled') {
    message.warning('随包内置 Skill 不可启停')
    return
  }
  try {
    await setSkillEnabled(row.name, enabled)
    message.success(enabled ? '已启用' : '已停用')
    await load()
  } catch (err) {
    if (err instanceof ApiError && (err.status === 409 || err.code === 'conflict')) {
      message.error(err.message || '拒绝修改随包内置')
      await load()
      return
    }
    message.error(err instanceof Error ? err.message : '启停失败')
    await load()
  }
}

function confirmDelete(row: SkillView): void {
  if (row.source === 'bundled') {
    message.warning('随包内置 Skill 不可删除')
    return
  }
  dialog.warning({
    title: '删除 Skill',
    content: `确认删除运行期 Skill「${row.name}」？此操作不可恢复。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: () => {
      void onDelete(row)
    },
  })
}

async function onDelete(row: SkillView): Promise<void> {
  try {
    await deleteSkill(row.name)
    message.success('已删除')
    await load()
  } catch (err) {
    message.error(apiErrorMessage(err, '删除失败'))
    await load()
  }
}

function openFilePicker(): void {
  fileInputRef.value?.click()
}

async function onFileSelected(event: Event): Promise<void> {
  const input = event.target as HTMLInputElement
  const file = input.files?.[0]
  input.value = ''
  if (file == null) {
    return
  }
  // trim：部分系统/重命名会带首尾空白，旧逻辑对「SKILL.md 」会误拒
  const lower = file.name.trim().toLowerCase().replace(/\\/g, '/')
  if (!lower.endsWith('.zip') && !lower.endsWith('.md')) {
    message.error(`仅支持上传 .zip 或 .md（当前文件名：${file.name}）`)
    return
  }
  busy.value = true
  try {
    openConfirm(await prepareSkillUpload(file))
  } catch (err) {
    message.error(apiErrorMessage(err, '解析 Skill 失败'))
  } finally {
    busy.value = false
  }
}

function openCompose(): void {
  composeName.value = ''
  composeDescription.value = ''
  composeBody.value = ''
  composeMaxCapability.value = 'read'
  composeRequiredTools.value = []
  composeKnowledgeCorpora.value = []
  composeOpen.value = true
  void ensureComposeOptions()
}

async function submitCompose(): Promise<void> {
  if (composeName.value.trim() === '' || composeDescription.value.trim() === '' || composeBody.value.trim() === '') {
    message.warning('请填写名称、描述与正文')
    return
  }
  busy.value = true
  try {
    const prepared = await prepareSkillCompose({
      name: composeName.value.trim(),
      description: composeDescription.value.trim(),
      body: composeBody.value,
      maxCapability: composeMaxCapability.value || undefined,
      requiredTools: composeRequiredTools.value,
      knowledgeCorpora: composeKnowledgeCorpora.value,
    })
    composeOpen.value = false
    openConfirm(prepared)
  } catch (err) {
    message.error(apiErrorMessage(err, '组装 Skill 失败'))
  } finally {
    busy.value = false
  }
}

async function onConfirmInstall(): Promise<void> {
  if (draft.value == null) {
    return
  }
  const current = draft.value
  const overwrite = current.runtimeNameExists
  busy.value = true
  try {
    await confirmSkillInstall(current.draftId, overwrite, confirmMaxCapability.value || 'read')
    message.success(overwrite ? '已覆盖安装' : '安装成功')
    confirmOpen.value = false
    draft.value = null
    await load()
  } catch (err) {
    message.error(apiErrorMessage(err, '确认安装失败'))
  } finally {
    busy.value = false
  }
}

async function onCancelConfirm(): Promise<void> {
  const current = draft.value
  confirmOpen.value = false
  draft.value = null
  if (current == null) {
    return
  }
  try {
    await discardSkillInstall(current.draftId)
  } catch {
    // 丢弃失败可忽略：TTL 会清
  }
}

const columns = computed<DataTableColumns<SkillView>>(() => [
  {
    title: '名称',
    key: 'name',
    width: colWidth('name', COL_WIDTH_NAME),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: 'left',
    titleAlign: 'left',
    ellipsis: { tooltip: true },
    render: (row) =>
      h(
        RouterLink,
        {
          class: 'skill-name-link',
          title: '查看详情',
          to: { name: 'skill-detail', params: { name: row.name } },
        },
        () => row.name,
      ),
  },
  {
    title: '描述',
    key: 'description',
    width: colWidth('description', COL_WIDTH_DESCRIPTION),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: COL_ALIGN,
    titleAlign: COL_ALIGN,
    ellipsis: { tooltip: true },
  },
  {
    title: tableHeaderTip(
      '来源',
      '内置（bundled）：随安装包提供，不可启停、不可删除、不可覆盖。运行期（runtime）：可启停与删除。',
    ),
    key: 'source',
    width: colWidth('source', COL_WIDTH_SOURCE),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: COL_ALIGN,
    titleAlign: COL_ALIGN,
    render: (row) =>
      cellCenter(
        h(
          NTag,
          { size: 'small', type: row.source === 'bundled' ? 'info' : 'success' },
          () => row.source,
        ),
      ),
  },
  {
    title: '知识库',
    key: 'knowledgeCorpora',
    width: colWidth('knowledgeCorpora', COL_WIDTH_KNOWLEDGE),
    minWidth: COL_MIN_WIDTH,
    resizable: true,
    align: COL_ALIGN,
    titleAlign: COL_ALIGN,
    render: (row) => {
      const keys = readStringList(row.metadata, 'knowledgeCorpora')
      if (keys.length === 0) {
        return cellCenter(cellDash())
      }
      return cellCenter(
        h(
          'div',
          { class: 'tag-group' },
          keys.map((key) => h(NTag, { size: 'small', bordered: false }, () => key)),
        ),
      )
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
        h(NSwitch, {
          value: row.enabled,
          disabled: row.source === 'bundled' || !auth.isAdminOrAbove,
          onUpdateValue: (v: boolean) => void onToggle(row, v),
        }),
      ),
  },
  {
    title: '操作',
    key: 'actions',
    width: colWidth('actions', COL_WIDTH_ACTIONS),
    minWidth: COL_WIDTH_ACTIONS,
    resizable: true,
    align: COL_ALIGN,
    titleAlign: COL_ALIGN,
    render: (row) => {
      const actions = [
        h(
          RouterLink,
          {
            class: 'row-act row-act-default',
            to: { name: 'skill-detail', params: { name: row.name } },
          },
          () => '详情',
        ),
      ]
      if (auth.isAdminOrAbove && row.source !== 'bundled') {
        actions.push(
          h(
            'button',
            {
              type: 'button',
              class: 'row-act row-act-danger',
              onClick: () => confirmDelete(row),
            },
            '删除',
          ),
        )
      }
      return cellCenter(h('div', { class: 'row-actions row-actions-center' }, actions))
    },
  },
])

onMounted(() => {
  void load()
})
</script>

<template>
  <DashboardPage
    title="Skill"
    description="管理 Agents 可用的技能。内置只读；自定义 Skill 可安装并启停。"
  >
    <template v-if="auth.isAdminOrAbove" #actions>
      <NSpace>
        <NButton :loading="busy" @click="openCompose">
          <template #icon><NIcon :component="Plus" /></template>
          手动创建
        </NButton>
        <NButton type="primary" :loading="busy" @click="openFilePicker">
          <template #icon><NIcon :component="Upload" /></template>
          上传 Skill
        </NButton>
      </NSpace>
      <input
        ref="fileInputRef"
        type="file"
        accept=".zip,SKILL.md,.md"
        class="file-input"
        @change="onFileSelected"
      />
    </template>

    <DashboardPanel title="Skill 列表" :padded="false">
      <NDataTable
        :columns="columns"
        :data="rows"
        :loading="loading"
        :bordered="false"
        :single-line="true"
        :on-unstable-column-resize="onColumnResize"
        class="skill-table"
      />
    </DashboardPanel>

    <NModal
      v-model:show="composeOpen"
      preset="card"
      title="新建 Skill"
      style="width: 600px"
      :mask-closable="!busy"
    >
      <NForm label-placement="top">
        <NFormItem label="名称（小写字母/数字/短横线）" required>
          <NInput v-model:value="composeName" placeholder="ops-checklist" :disabled="busy" />
        </NFormItem>
        <NFormItem label="描述" required>
          <NInput v-model:value="composeDescription" placeholder="何时使用该 Skill" :disabled="busy" />
        </NFormItem>
        <NFormItem label="权限级别" feedback="声明该 Skill 预期的最高操作级别">
          <NSelect
            v-model:value="composeMaxCapability"
            :options="CAPABILITY_OPTIONS"
            :disabled="busy"
          />
        </NFormItem>
        <NFormItem label="绑定工具（requiredTools）">
          <NDynamicTags v-model:value="composeRequiredTools" :disabled="busy">
            <template #input="{ submit, deactivate }">
              <NSelect
                size="small"
                filterable
                placeholder="选择业务工具"
                :options="availableBoundToolOptions"
                :loading="composeOptionsLoading"
                :fallback-option="false"
                style="min-width: 180px"
                @update:value="(v: string | null) => { if (v != null && v !== '') { submit(v); deactivate() } }"
                @blur="deactivate"
              />
            </template>
          </NDynamicTags>
        </NFormItem>
        <NFormItem label="知识库（knowledgeCorpora）">
          <NDynamicTags v-model:value="composeKnowledgeCorpora" :disabled="busy">
            <template #input="{ submit, deactivate }">
              <NSelect
                size="small"
                filterable
                placeholder="选择已启用语料"
                :options="availableCorpusOptions"
                :loading="composeOptionsLoading"
                :fallback-option="false"
                style="min-width: 180px"
                @update:value="(v: string | null) => { if (v != null && v !== '') { submit(v); deactivate() } }"
                @blur="deactivate"
              />
            </template>
          </NDynamicTags>
        </NFormItem>
        <NFormItem label="正文（Markdown）" required>
          <NInput
            v-model:value="composeBody"
            type="textarea"
            :rows="10"
            placeholder="# 步骤&#10;..."
            :disabled="busy"
          />
        </NFormItem>
      </NForm>
      <template #footer>
        <NSpace justify="end">
          <NButton :disabled="busy" @click="composeOpen = false">取消</NButton>
          <NButton type="primary" :loading="busy" @click="submitCompose">下一步</NButton>
        </NSpace>
      </template>
    </NModal>

    <NModal
      v-model:show="confirmOpen"
      preset="card"
      title="确认安装"
      style="width: 520px"
      :mask-closable="!busy"
      @update:show="(v: boolean) => { if (!v) void onCancelConfirm() }"
    >
      <div v-if="draft" class="confirm-body">
        <div class="confirm-head">
          <div class="confirm-name">{{ draft.name }}</div>
          <p class="confirm-desc">{{ draft.description }}</p>
        </div>
        <div class="confirm-tags">
          <NTag size="small" :bordered="false">来源 {{ draft.packageSource }}</NTag>
          <NTag size="small" :bordered="false">资源 {{ draft.resourceCount }}</NTag>
          <NTag size="small" :bordered="false" :type="draft.enabled ? 'success' : 'default'">
            {{ draft.enabled ? '启用' : '停用' }}
          </NTag>
        </div>
        <div v-if="draft.requiredTools.length > 0" class="confirm-extra">
          <span class="confirm-extra-label">工具</span>
          <span>{{ draft.requiredTools.join(', ') }}</span>
        </div>
        <div v-if="draft.knowledgeCorpora.length > 0" class="confirm-extra">
          <span class="confirm-extra-label">知识库</span>
          <span>{{ draft.knowledgeCorpora.join(', ') }}</span>
        </div>
        <NForm label-placement="top" class="confirm-form">
          <NFormItem label="权限级别">
            <NSelect
              v-model:value="confirmMaxCapability"
              :options="CAPABILITY_OPTIONS"
              :disabled="busy"
            />
          </NFormItem>
        </NForm>
        <div v-if="draft.runtimeNameExists" class="confirm-warn">
          运行期已存在同名 Skill，确认后将覆盖。
        </div>
      </div>
      <template #footer>
        <NSpace justify="end">
          <NButton :disabled="busy" @click="void onCancelConfirm()">取消</NButton>
          <NButton type="primary" :loading="busy" @click="onConfirmInstall">确认安装</NButton>
        </NSpace>
      </template>
    </NModal>
  </DashboardPage>
</template>

<style scoped>
:deep(.skill-table .n-data-table-th) {
  font-weight: 650;
}
:deep(.skill-table .n-data-table-td) {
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
.tag-group {
  display: flex;
  flex-wrap: wrap;
  justify-content: center;
  gap: 4px;
}
.file-input {
  display: none;
}
.skill-name-link {
  color: var(--n-primary-color, #2080f0);
  text-decoration: underline;
  text-underline-offset: 2px;
}
.skill-name-link:hover {
  opacity: 0.85;
}
:deep(.row-actions a.row-act) {
  text-decoration: none;
  box-sizing: border-box;
}
.confirm-body {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.confirm-head {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.confirm-name {
  font-size: 16px;
  font-weight: 650;
  line-height: 1.35;
  word-break: break-all;
}
.confirm-desc {
  margin: 0;
  color: #4b5563;
  font-size: 13px;
  line-height: 1.55;
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 4;
  overflow: hidden;
}
.confirm-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
}
.confirm-extra {
  display: grid;
  grid-template-columns: 52px 1fr;
  gap: 8px;
  align-items: start;
  color: #4b5563;
  font-size: 13px;
  line-height: 1.45;
}
.confirm-extra-label {
  color: #8b909a;
}
.confirm-form {
  margin-top: 2px;
  padding-top: 4px;
  border-top: 1px solid #eef0f3;
}
.confirm-form :deep(.n-form-item) {
  margin-bottom: 0;
}
.confirm-warn {
  padding: 10px 12px;
  border-radius: 8px;
  background: #fff7ed;
  color: #9a3412;
  font-size: 13px;
  line-height: 1.45;
}
</style>
