<script setup lang="ts">
import {
  assignSystemModel,
  removeSystemModel,
  type SystemModelAssignment,
} from '@/api/systemModels'
import type { LlmProviderItem } from '@/api/providers'
import type { LlmModel } from '@/types/admin'
import { multimodalRequiredTag, systemRoleTitle } from '@/utils/systemModelLabels'
import { MODEL_SELECT_THEME } from '@/constants/selectTheme'
import {
  NButton,
  NSelect,
  NTag,
  useDialog,
  useMessage,
  type SelectOption,
} from 'naive-ui'
import { computed, ref } from 'vue'

const UNASSIGNED_MODEL_ID = ''
const UNASSIGNED_STATUS_LABEL = '未配置'
const NONE_PROVIDER_LABEL = '未归属供应商'
const ASSIGN_ERROR_MESSAGE = '指定系统模型失败'
const FALLBACK_ERROR_MESSAGE = '更新备选模型失败'
const CONFIRM_ASSIGN_TITLE = '确认切换主模型'
const CONFIRM_CLEAR_TITLE = '确认清空主模型'
const CONFIRM_POSITIVE_TEXT = '确认'
const CONFIRM_NEGATIVE_TEXT = '取消'


const props = withDefaults(
  defineProps<{
    assignments: SystemModelAssignment[]
    models: LlmModel[]
    providers: LlmProviderItem[]
    selectedModels: Record<string, string>
    selectedFallbacks: Record<string, string[]>
    /** 非 superadmin：只读展示系统模型绑定 */
    readonly?: boolean
  }>(),
  { readonly: false, providers: () => [] },
)

const providerNameById = computed(() => {
  const map = new Map<string, string>()
  for (const provider of props.providers) {
    map.set(provider.id, provider.name)
  }
  return map
})

function modelOptionLabel(model: LlmModel): string {
  const providerId = model.providerId
  let providerLabel = NONE_PROVIDER_LABEL
  if (providerId != null && providerId !== '') {
    const name = providerNameById.value.get(providerId)
    if (name != null && name !== '') {
      providerLabel = name
    } else {
      providerLabel = providerId
    }
  }
  return `${providerLabel} / ${model.name}`
}

const emit = defineEmits<{
  'update:selectedModels': [Record<string, string>]
  'update:selectedFallbacks': [Record<string, string[]>]
  saved: []
  'goto-providers': []
}>()

const message = useMessage()
const dialog = useDialog()
const savingAliases = ref<Set<string>>(new Set())
/** 取消确认后强制重挂载主模型下拉，避免仍显示未确认的选项 */
const primarySelectNonce = ref<Record<string, number>>({})

function bumpPrimarySelect(alias: string): void {
  primarySelectNonce.value = {
    ...primarySelectNonce.value,
    [alias]: (primarySelectNonce.value[alias] ?? 0) + 1,
  }
}

function modelsForAssignment(row: SystemModelAssignment): LlmModel[] {
  const out: LlmModel[] = []
  for (const model of props.models) {
    if (model.enabled === false) {
      continue
    }
    if (row.kind === 'chat') {
      if (model.modelType !== 'chat') {
        continue
      }
      if (row.requiresVision && model.vision !== true) {
        continue
      }
      out.push(model)
      continue
    }
    if (model.modelType === row.kind) {
      out.push(model)
    }
  }
  return out
}

function primarySelectValue(row: SystemModelAssignment): string | null {
  const modelId = props.selectedModels[row.alias]
  if (modelId == null || modelId === UNASSIGNED_MODEL_ID) {
    return null
  }
  return modelId
}

function primaryOptionsForAssignment(row: SystemModelAssignment): SelectOption[] {
  const options: SelectOption[] = []
  for (const model of modelsForAssignment(row)) {
    options.push({ label: modelOptionLabel(model), value: model.id })
  }
  return options
}

/** 备选模型选项：与主模型同池，排除当前主模型 */
function fallbackOptionsForAssignment(row: SystemModelAssignment): SelectOption[] {
  const primaryId = props.selectedModels[row.alias] ?? UNASSIGNED_MODEL_ID
  const options: SelectOption[] = []
  for (const model of modelsForAssignment(row)) {
    if (model.id === primaryId) {
      continue
    }
    options.push({ label: modelOptionLabel(model), value: model.id })
  }
  return options
}

function fallbacksForAssign(
  row: SystemModelAssignment,
  selectedModels: Record<string, string>,
  selectedFallbacks: Record<string, string[]>,
): string[] {
  if (row.kind !== 'chat') {
    return []
  }
  const primaryId = selectedModels[row.alias] ?? UNASSIGNED_MODEL_ID
  const picked = selectedFallbacks[row.alias] ?? []
  const out: string[] = []
  for (const id of picked) {
    if (id === primaryId) {
      continue
    }
    out.push(id)
  }
  return out
}

function isSaving(alias: string): boolean {
  return savingAliases.value.has(alias)
}

function setSaving(alias: string, saving: boolean): void {
  const next = new Set(savingAliases.value)
  if (saving) {
    next.add(alias)
  } else {
    next.delete(alias)
  }
  savingAliases.value = next
}

async function persistAssignment(
  row: SystemModelAssignment,
  selectedModels: Record<string, string>,
  selectedFallbacks: Record<string, string[]>,
): Promise<void> {
  const modelId = selectedModels[row.alias]
  const fallbacks = fallbacksForAssign(row, selectedModels, selectedFallbacks)
  if (modelId == null || modelId === UNASSIGNED_MODEL_ID) {
    if (row.reserved) {
      await removeSystemModel(row.alias)
      return
    }
    await assignSystemModel(row.alias, {
      kind: row.kind,
      requiresVision: row.requiresVision,
      description: row.description ?? undefined,
      modelId: null,
      fallbacks,
    })
    return
  }
  await assignSystemModel(row.alias, {
    kind: row.kind,
    requiresVision: row.requiresVision,
    description: row.description ?? undefined,
    modelId,
    fallbacks,
  })
}

function modelDisplayName(modelId: string): string {
  if (modelId === UNASSIGNED_MODEL_ID) {
    return UNASSIGNED_STATUS_LABEL
  }
  for (const model of props.models) {
    if (model.id === modelId) {
      return modelOptionLabel(model)
    }
  }
  return modelId
}

function confirmContent(row: SystemModelAssignment, nextModelId: string): string {
  const role = systemRoleTitle(row)
  if (nextModelId === UNASSIGNED_MODEL_ID) {
    return `确认清空「${role}」的主模型？清空后相关能力可能不可用。`
  }
  return `确认将「${role}」的主模型切换为「${modelDisplayName(nextModelId)}」？`
}

async function applyPrimaryChange(row: SystemModelAssignment, modelId: string): Promise<void> {
  const previousModels = props.selectedModels
  const nextModels = { ...props.selectedModels, [row.alias]: modelId }
  emit('update:selectedModels', nextModels)
  setSaving(row.alias, true)
  try {
    await persistAssignment(row, nextModels, props.selectedFallbacks)
    message.success('系统模型已更新')
    emit('saved')
  } catch (err) {
    emit('update:selectedModels', previousModels)
    message.error(err instanceof Error ? err.message : ASSIGN_ERROR_MESSAGE)
  } finally {
    setSaving(row.alias, false)
  }
}

function onPrimaryChange(row: SystemModelAssignment, modelId: string | null): void {
  if (isSaving(row.alias)) {
    return
  }
  const nextModelId = modelId == null ? UNASSIGNED_MODEL_ID : modelId
  const currentId = props.selectedModels[row.alias] ?? UNASSIGNED_MODEL_ID
  if (nextModelId === currentId) {
    return
  }
  const clearing = nextModelId === UNASSIGNED_MODEL_ID
  dialog.warning({
    title: clearing ? CONFIRM_CLEAR_TITLE : CONFIRM_ASSIGN_TITLE,
    content: confirmContent(row, nextModelId),
    positiveText: CONFIRM_POSITIVE_TEXT,
    negativeText: CONFIRM_NEGATIVE_TEXT,
    onPositiveClick: () => applyPrimaryChange(row, nextModelId),
    onNegativeClick: () => {
      bumpPrimarySelect(row.alias)
    },
    onClose: () => {
      bumpPrimarySelect(row.alias)
    },
  })
}

async function onFallbacksChange(
  row: SystemModelAssignment,
  fallbacks: string[] | null,
): Promise<void> {
  if (isSaving(row.alias)) {
    return
  }
  const previousFallbacks = props.selectedFallbacks
  const nextFallbacks = {
    ...props.selectedFallbacks,
    [row.alias]: fallbacks == null ? [] : [...fallbacks],
  }
  emit('update:selectedFallbacks', nextFallbacks)
  setSaving(row.alias, true)
  try {
    await persistAssignment(row, props.selectedModels, nextFallbacks)
    message.success('备选模型已更新')
    emit('saved')
  } catch (err) {
    emit('update:selectedFallbacks', previousFallbacks)
    message.error(err instanceof Error ? err.message : FALLBACK_ERROR_MESSAGE)
  } finally {
    setSaving(row.alias, false)
  }
}

function confirmDelete(row: SystemModelAssignment): void {
  if (row.reserved || isSaving(row.alias)) {
    return
  }
  dialog.warning({
    title: '删除场景模型',
    content: `确认删除场景模型「${row.alias}」？若仍有调用使用该名称，网关会拒绝。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: async () => {
      setSaving(row.alias, true)
      try {
        await removeSystemModel(row.alias)
        message.success('已删除场景模型')
        emit('saved')
      } catch (err) {
        message.error(err instanceof Error ? err.message : '删除场景模型失败')
      } finally {
        setSaving(row.alias, false)
      }
    },
  })
}
</script>

<template>
  <div class="system-model-cards">
    <article
      v-for="row in assignments"
      :key="row.alias"
      class="model-card"
      :class="selectedModels[row.alias] ? 'is-bound' : 'is-empty'"
    >
      <header class="card-header">
        <div class="card-heading">
          <div class="card-title-row">
            <h3 class="card-title">{{ systemRoleTitle(row) }}</h3>
            <span
              class="vc-badge"
              :class="selectedModels[row.alias] ? 'vc-badge-success' : 'vc-badge-warning'"
            >
              {{ selectedModels[row.alias] ? '已绑定' : UNASSIGNED_STATUS_LABEL }}
            </span>
            <NTag v-if="row.requiresVision" size="small" type="info" :bordered="false">
              {{ multimodalRequiredTag() }}
            </NTag>
          </div>
          <div class="card-alias">{{ row.alias }}</div>
        </div>
        <NButton
          v-if="!row.reserved && !readonly"
          size="small"
          quaternary
          type="error"
          :loading="isSaving(row.alias)"
          @click="confirmDelete(row)"
        >
          删除
        </NButton>
      </header>

      <div class="card-fields">
        <label class="field">
          <span class="field-label">主模型</span>
          <NSelect
            class="model-select"
            size="medium"
            :theme-overrides="MODEL_SELECT_THEME"
            :key="`${row.alias}-${primarySelectNonce[row.alias] ?? 0}`"
            :value="primarySelectValue(row)"
            :options="primaryOptionsForAssignment(row)"
            :placeholder="UNASSIGNED_STATUS_LABEL"
            :clearable="primarySelectValue(row) != null"
            :disabled="readonly || modelsForAssignment(row).length === 0 || isSaving(row.alias)"
            @update:value="(value: string | null) => onPrimaryChange(row, value)"
          />
        </label>

        <label v-if="row.kind === 'chat'" class="field">
          <span class="field-label">备选模型</span>
          <NSelect
            class="model-select"
            size="medium"
            :theme-overrides="MODEL_SELECT_THEME"
            :value="selectedFallbacks[row.alias] ?? []"
            :options="fallbackOptionsForAssignment(row)"
            :disabled="readonly || modelsForAssignment(row).length === 0 || isSaving(row.alias)"
            multiple
            clearable
            max-tag-count="responsive"
            placeholder="未设置备选模型"
            @update:value="(value: string[] | null) => onFallbacksChange(row, value)"
          />
        </label>

        <NButton
          v-if="!readonly && modelsForAssignment(row).length === 0"
          size="small"
          secondary
          type="primary"
          class="provider-link"
          @click="emit('goto-providers')"
        >
          去登记模型
        </NButton>
      </div>
    </article>
  </div>
</template>

<style scoped>
.system-model-cards {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  gap: 14px;
}

.model-card {
  min-width: 0;
  padding: 18px;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  box-shadow: 0 1px 2px rgba(67, 72, 91, 0.03);
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}

.model-card.is-bound {
  background: #fff;
}

.model-card.is-empty {
  background: #fafbfc;
}

.model-card:hover {
  border-color: var(--vc-accent-edge);
  box-shadow: 0 0 0 1px var(--vc-accent-ring-soft);
}

.card-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 16px;
  padding-bottom: 14px;
  border-bottom: 1px solid #eef0f3;
}

.card-heading {
  min-width: 0;
}

.card-title-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 7px;
}

.card-title {
  margin: 0;
  color: var(--vc-text-strong);
  font-size: 15px;
  font-weight: 650;
  line-height: 24px;
}

.card-alias {
  margin-top: 2px;
  color: #8b909a;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  line-height: 18px;
}

.card-fields {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.field {
  display: flex;
  flex-direction: column;
  gap: 6px;
}

.field-label {
  color: #8b909a;
  font-size: 12px;
  font-weight: 500;
  line-height: 18px;
}

.model-select {
  width: 100%;
}

.model-select :deep(.n-base-selection-label) {
  font-weight: 600;
}

.model-select :deep(.n-base-selection-tags) {
  padding: 4px 10px;
}

.model-select :deep(.n-tag) {
  border-radius: var(--vc-radius-dense);
}

.provider-link {
  align-self: flex-start;
}

@media (max-width: 640px) {
  .system-model-cards {
    grid-template-columns: 1fr;
  }
}
</style>
