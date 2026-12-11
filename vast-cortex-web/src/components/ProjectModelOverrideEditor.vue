<script setup lang="ts">
import {
  listApiKeys,
  type ApiKeyItem,
} from '@/api/apiKeys'
import {
  listProjectModelOverrides,
  saveProjectModelOverrides,
  type OverrideCell,
  type ProjectModelOverrideWriteBody,
  type ProjectModelOverridesView,
} from '@/api/projects'
import type { LlmProviderItem } from '@/api/providers'
import type { SystemModelAssignment } from '@/api/systemModels'
import type { LlmModel } from '@/types/admin'
import { MODEL_SELECT_THEME } from '@/constants/selectTheme'
import DashboardPanel from '@/components/DashboardPanel.vue'
import { NDataTable, NSelect, NTag, useDialog, useMessage } from 'naive-ui'
import type { SelectOption, SelectProps } from 'naive-ui'
import { computed, h, onMounted, ref } from 'vue'

/** 单元格「系统默认」哨兵值：选它即清除覆盖。 */
const SYSTEM_DEFAULT = ''

const CONFIRM_SET_TITLE = '确认设置覆盖'
const CONFIRM_SWITCH_TITLE = '确认切换覆盖'
const CONFIRM_CLEAR_TITLE = '确认清除覆盖'
const CONFIRM_POSITIVE_TEXT = '确认'
const CONFIRM_NEGATIVE_TEXT = '取消'

/** 表格内下拉高度（不必与上方系统模型卡 40px 对齐）。 */
const TABLE_SELECT_HEIGHT = '32px'

/** 表格内下拉：字色/字号与系统模型一致，高度略紧凑。 */
const TABLE_SELECT_THEME: NonNullable<SelectProps['themeOverrides']> = {
  peers: {
    InternalSelection: {
      ...MODEL_SELECT_THEME.peers?.InternalSelection,
      heightSmall: TABLE_SELECT_HEIGHT,
      fontSizeSmall: '13px',
      paddingSingle: '0 10px',
    },
  },
}

/** 已覆盖格：沿用表格字号/字色，仅用暖橙底 + 橙边区分。 */
const OVERRIDE_SELECT_THEME: NonNullable<SelectProps['themeOverrides']> = {
  peers: {
    InternalSelection: {
      ...TABLE_SELECT_THEME.peers?.InternalSelection,
      color: '#fff7ed',
      colorActive: '#ffffff',
      border: '1px solid #fdba74',
      borderHover: '1px solid #ef7f1e',
      borderActive: '1px solid #ef7f1e',
      borderFocus: '1px solid #ef7f1e',
    },
  },
}

/** 五列顺序与列头角色说明 */
const ALL_KEYS = ['default', 'vision', 'embedding', 'rerank', 'ocr']
const KEY_TITLES: Record<string, string> = {
  default: 'default · 对话',
  vision: 'vision · 看图',
  embedding: 'embedding · 向量',
  rerank: 'rerank · 重排',
  ocr: 'ocr · 文字识别',
}

const props = withDefaults(
  defineProps<{
    assignments: SystemModelAssignment[]
    models: LlmModel[]
    providers?: LlmProviderItem[]
  }>(),
  { providers: () => [] },
)

const message = useMessage()
const dialog = useDialog()
const keys = ref<ApiKeyItem[]>([])
const overrides = ref<ProjectModelOverridesView[]>([])
const loading = ref(false)
const saving = ref<Set<string>>(new Set())
/** 取消确认后强制重挂下拉，避免仍显示未确认的选项。 */
const selectNonce = ref<Record<string, number>>({})

const providerNameById = computed(() => {
  const map = new Map<string, string>()
  for (const provider of props.providers) {
    map.set(provider.id, provider.name)
  }
  return map
})

function modelOptionLabel(model: LlmModel): string {
  const name = model.name || model.id
  const providerId = model.providerId
  if (providerId == null || providerId === '') {
    return name
  }
  const providerName = providerNameById.value.get(providerId)
  if (providerName != null && providerName !== '') {
    return `${providerName} / ${name}`
  }
  return `${providerId} / ${name}`
}

const overridesByProject = computed(() => {
  const map = new Map<string, ProjectModelOverridesView>()
  for (const row of overrides.value) {
    map.set(row.project, row)
  }
  return map
})

function selectKey(project: string, key: string): string {
  return `${project}:${key}`
}

function bumpSelect(project: string, key: string): void {
  const id = selectKey(project, key)
  selectNonce.value = {
    ...selectNonce.value,
    [id]: (selectNonce.value[id] ?? 0) + 1,
  }
}
/** 场景别名 = 非保留的 chat 别名；vision 列只列可看图的。 */
function scenarioOptions(key: string): SelectOption[] {
  const out: SelectOption[] = []
  for (const row of props.assignments) {
    if (row.reserved || row.kind !== 'chat' || row.modelId == null || row.modelId === '') {
      continue
    }
    if (key === 'vision') {
      const model = props.models.find((m) => m.id === row.modelId)
      if (model?.vision !== true) {
        continue
      }
    }
    out.push({ label: row.alias, value: row.alias })
  }
  return out
}

function inferenceOptions(key: string): SelectOption[] {
  const out: SelectOption[] = []
  for (const model of props.models) {
    if (model.modelType === key && model.enabled !== false) {
      out.push({ label: modelOptionLabel(model), value: model.id })
    }
  }
  return out
}

function optionsFor(key: string, project: string): SelectOption[] {
  const body = key === 'default' || key === 'vision'
    ? scenarioOptions(key)
    : inferenceOptions(key)
  const options = [{ label: '系统默认', value: SYSTEM_DEFAULT }, ...body]
  // 覆盖失效时目标可能已不在选项里（场景被删 / 模型停用）：补一个占位项，让格子能显示当前值
  const current = cellValue(project, key)
  if (current !== SYSTEM_DEFAULT && !options.some((o) => o.value === current)) {
    options.push({ label: `${current}（已失效）`, value: current })
  }
  return options
}

function cell(row: ProjectModelOverridesView | undefined, key: string): OverrideCell | null {
  if (row == null) {
    return null
  }
  return (row.models as unknown as Record<string, OverrideCell | null>)[key] ?? null
}

function cellValue(project: string, key: string): string {
  return cell(overridesByProject.value.get(project), key)?.value ?? SYSTEM_DEFAULT
}

function displayLabel(project: string, key: string, value: string): string {
  if (value === SYSTEM_DEFAULT) {
    return '系统默认'
  }
  const options = optionsFor(key, project)
  for (const option of options) {
    if (option.value === value) {
      return option.label == null ? value : String(option.label)
    }
  }
  return value
}

function confirmTitle(from: string, to: string): string {
  if (to === SYSTEM_DEFAULT) {
    return CONFIRM_CLEAR_TITLE
  }
  if (from === SYSTEM_DEFAULT) {
    return CONFIRM_SET_TITLE
  }
  return CONFIRM_SWITCH_TITLE
}

function confirmContent(project: string, key: string, from: string, to: string): string {
  const role = KEY_TITLES[key] ?? key
  const fromLabel = displayLabel(project, key, from)
  const toLabel = displayLabel(project, key, to)
  if (to === SYSTEM_DEFAULT) {
    return `确认将项目「${project}」的 ${role} 从「${fromLabel}」恢复为系统默认？`
  }
  if (from === SYSTEM_DEFAULT) {
    return `确认将项目「${project}」的 ${role} 覆盖为「${toLabel}」？`
  }
  return `确认将项目「${project}」的 ${role} 从「${fromLabel}」切换为「${toLabel}」？`
}

async function refresh(): Promise<void> {
  loading.value = true
  try {
    const [keyRows, overrideRows] = await Promise.all([listApiKeys(), listProjectModelOverrides()])
    keys.value = keyRows
    overrides.value = overrideRows
  } catch {
    message.error('加载模型覆盖失败')
  } finally {
    loading.value = false
  }
}

/** 选值即写、选回「系统默认」即删：整行 PUT，后端按键独立落库。 */
async function applyCellChange(project: string, key: string, value: string): Promise<void> {
  const body: ProjectModelOverrideWriteBody = {}
  for (const k of ALL_KEYS) {
    const current = k === key ? value : cellValue(project, k)
    body[k as keyof ProjectModelOverrideWriteBody] =
      current === SYSTEM_DEFAULT ? null : current
  }
  saving.value = new Set(saving.value).add(project)
  try {
    const saved = await saveProjectModelOverrides(project, body)
    const next = overrides.value.filter((row) => row.project !== project)
    next.push(saved)
    overrides.value = next
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存覆盖失败')
    bumpSelect(project, key)
  } finally {
    const rest = new Set(saving.value)
    rest.delete(project)
    saving.value = rest
  }
}

function onCellChange(project: string, key: string, value: string | null): void {
  if (saving.value.has(project)) {
    return
  }
  const next = value ?? SYSTEM_DEFAULT
  const current = cellValue(project, key)
  if (next === current) {
    return
  }
  let confirmed = false
  dialog.warning({
    title: confirmTitle(current, next),
    content: confirmContent(project, key, current, next),
    positiveText: CONFIRM_POSITIVE_TEXT,
    negativeText: CONFIRM_NEGATIVE_TEXT,
    onPositiveClick: () => {
      confirmed = true
      return applyCellChange(project, key, next)
    },
    onNegativeClick: () => {
      bumpSelect(project, key)
    },
    onClose: () => {
      if (!confirmed) {
        bumpSelect(project, key)
      }
    },
  })
}

function selectNode(project: string, key: string, overridden: boolean) {
  const id = selectKey(project, key)
  return h(NSelect, {
    key: `${id}:${selectNonce.value[id] ?? 0}`,
    size: 'small',
    value: cellValue(project, key) || SYSTEM_DEFAULT,
    options: optionsFor(key, project),
    themeOverrides: overridden ? OVERRIDE_SELECT_THEME : TABLE_SELECT_THEME,
    loading: saving.value.has(project),
    onUpdateValue: (value: string | null) => {
      onCellChange(project, key, value)
    },
  })
}

/** 单元格：覆盖 = 橙底橙边；默认 = 灰显；失效标红。 */
function cellNode(project: string, key: string) {
  const state = cell(overridesByProject.value.get(project), key)
  const overridden = state != null
  const classes = ['override-cell']
  if (!overridden) {
    classes.push('override-cell-default')
  } else if (state.usable) {
    classes.push('override-cell-active')
  } else {
    classes.push('override-cell-broken')
  }
  const children = [selectNode(project, key, overridden && state.usable)]
  if (overridden && !state.usable) {
    children.push(
      h(
        NTag,
        { size: 'small', type: 'error', bordered: false, class: 'override-broken' },
        { default: () => '已失效' },
      ),
    )
  }
  return h('div', { class: classes.join(' ') }, children)
}

const columns = computed(() => [
  { title: '项目', key: 'name', minWidth: 120 },
  ...ALL_KEYS.map((key) => ({
    title: KEY_TITLES[key],
    key,
    minWidth: 150,
    render: (row: ApiKeyItem) => cellNode(row.name, key),
  })),
])

onMounted(() => {
  void refresh()
})
</script>

<template>
  <section class="override-editor">
    <DashboardPanel title="项目专属模型" :padded="false">
      <template #extra>
        <div class="override-legend">
          <span class="legend-item">
            <span class="legend-swatch legend-swatch-override">已覆盖</span>
          </span>
          <span class="legend-item">
            <span class="legend-swatch legend-swatch-default">系统默认</span>
          </span>
        </div>
      </template>
      <div class="override-body">
        <p class="override-desc">
          按项目指定专用模型。对话 / 看图（default、vision）从「系统模型」场景里选，改完立即生效；
          向量 / 重排 / OCR 从模型目录里选，端侧下次拉配置时生效。
          不指定则跟随全局，选回「系统默认」可取消覆盖。
        </p>
        <div v-if="keys.length === 0 && !loading" class="override-empty">
          尚无 API Key（项目），先到「API Keys」创建
        </div>
        <NDataTable
          v-else
          class="override-table"
          :columns="columns"
          :data="keys"
          :loading="loading"
          size="small"
          :bordered="false"
        />
      </div>
    </DashboardPanel>
  </section>
</template>

<style scoped>
.override-editor {
  margin-top: 20px;
}
.override-legend {
  display: flex;
  align-items: center;
  gap: 12px;
  font-size: 12px;
  color: #6b7280;
}
.legend-item {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}
.legend-swatch {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  height: 22px;
  padding: 0 8px;
  border-radius: var(--vc-radius-dense);
  font-size: 12px;
  line-height: 1;
  color: #333333;
}
.legend-swatch-override {
  background: #fff7ed;
  border: 1px solid #fdba74;
}
.legend-swatch-default {
  background: #f3f4f6;
  border: 1px solid transparent;
}
.override-body {
  padding: 14px 18px 18px;
}
.override-desc {
  margin: 0 0 12px;
  font-size: 12px;
  line-height: 1.6;
  color: #8b909a;
}
.override-empty {
  padding: 22px 16px;
  border: 1px dashed #e6e8ec;
  border-radius: var(--vc-radius-control);
  background: #fafbfc;
  color: #8b909a;
  font-size: 13px;
  text-align: center;
}
.override-table :deep(thead th) {
  padding: 8px 10px;
  background: transparent;
  font-size: 12px;
  font-weight: 600;
  color: #8b909a;
}
.override-table :deep(tbody td) {
  padding: 7px 10px;
}
.override-table :deep(tbody tr:hover) {
  background: #fafbfc;
}
.override-table :deep(tbody td:first-child) {
  font-weight: 650;
  color: var(--vc-text-strong);
  white-space: nowrap;
}
.override-cell {
  display: flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.override-broken {
  flex-shrink: 0;
}
.override-cell :deep(.n-select) {
  flex: 1;
  min-width: 0;
}
</style>
