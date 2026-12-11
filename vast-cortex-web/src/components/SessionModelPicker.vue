<script setup lang="ts">
import type { LlmProviderItem } from '@/api/providers'
import type { LlmModel } from '@/types/admin'
import { NPopover, NSpin } from 'naive-ui'
import { computed, ref, watch } from 'vue'

const FOLLOW_DEFAULT_VALUE = ''
const FOLLOW_PROVIDER_ID = '__follow__'
const FOLLOW_DEFAULT_LABEL = '跟随系统对话模型'
const FOLLOW_DEFAULT_SHORT = '系统默认'
const NONE_PROVIDER_ID = '_none'
const NONE_PROVIDER_LABEL = '未分组'
const PROVIDER_COLUMN_LABEL = '供应商'
const MODEL_COLUMN_LABEL = '模型'
const VISION_MODEL_MARK = ' ※'

const props = withDefaults(
  defineProps<{
    /**
     * 当前选用：目录模型 id；空串 = 跟随系统 default；null = 尚未选定。
     */
    modelValue: string | null
    models: LlmModel[]
    providers: LlmProviderItem[]
    disabled?: boolean
    loading?: boolean
    placeholder?: string
  }>(),
  {
    disabled: false,
    loading: false,
    placeholder: '选择对话模型',
  },
)

const emit = defineEmits<{
  'update:modelValue': [value: string | null]
}>()

const open = ref(false)
/** 左侧当前浏览的供应商 */
const browseProviderId = ref<string>('')

const providerNameById = computed(() => {
  const map = new Map<string, string>()
  for (const p of props.providers) {
    map.set(p.id, p.name)
  }
  return map
})

const eligibleModels = computed(() => {
  const result: LlmModel[] = []
  for (const m of props.models) {
    if (m.modelType !== 'chat') {
      continue
    }
    if (m.enabled === false) {
      continue
    }
    result.push(m)
  }
  return result
})

interface ProviderBucket {
  id: string
  label: string
  models: LlmModel[]
}

const providerBuckets = computed((): ProviderBucket[] => {
  const byProvider = new Map<string, LlmModel[]>()
  for (const m of eligibleModels.value) {
    let key = m.providerId
    if (key == null || key === '') {
      key = NONE_PROVIDER_ID
    }
    let bucket = byProvider.get(key)
    if (bucket == null) {
      bucket = []
      byProvider.set(key, bucket)
    }
    bucket.push(m)
  }
  const buckets: ProviderBucket[] = []
  for (const [providerId, models] of byProvider) {
    let label = NONE_PROVIDER_LABEL
    if (providerId !== NONE_PROVIDER_ID) {
      const name = providerNameById.value.get(providerId)
      if (name != null && name !== '') {
        label = name
      } else {
        label = providerId
      }
    }
    buckets.push({ id: providerId, label, models })
  }
  buckets.sort((a, b) => a.label.localeCompare(b.label, 'zh-CN'))
  return buckets
})

const selectedModel = computed((): LlmModel | null => {
  const id = props.modelValue
  if (id == null || id === '') {
    return null
  }
  for (const m of eligibleModels.value) {
    if (m.id === id) {
      return m
    }
  }
  return null
})

const isFollowDefault = computed(() => {
  return props.modelValue === FOLLOW_DEFAULT_VALUE
})

function selectedProviderLabel(model: LlmModel): string {
  const pid = model.providerId
  if (pid == null || pid === '') {
    return NONE_PROVIDER_LABEL
  }
  const name = providerNameById.value.get(pid)
  if (name != null && name !== '') {
    return name
  }
  return pid
}

const triggerParts = computed((): { provider: string; model: string } | null => {
  if (props.modelValue === FOLLOW_DEFAULT_VALUE) {
    return {
      provider: FOLLOW_DEFAULT_SHORT,
      model: 'default',
    }
  }
  const model = selectedModel.value
  if (model == null) {
    return null
  }
  let name = modelDisplayName(model)
  if (model.vision === true) {
    name = name + VISION_MODEL_MARK
  }
  return {
    provider: selectedProviderLabel(model),
    model: name,
  }
})

const triggerFallback = computed(() => {
  if (props.modelValue != null && props.modelValue !== FOLLOW_DEFAULT_VALUE) {
    return props.modelValue
  }
  return props.placeholder
})

const triggerTitle = computed(() => {
  const parts = triggerParts.value
  if (parts != null) {
    return `${parts.provider} · ${parts.model}`
  }
  return triggerFallback.value
})

const browseModels = computed((): LlmModel[] => {
  if (browseProviderId.value === FOLLOW_PROVIDER_ID) {
    return []
  }
  for (const bucket of providerBuckets.value) {
    if (bucket.id === browseProviderId.value) {
      return bucket.models
    }
  }
  return []
})

const browseProviderLabel = computed(() => {
  if (browseProviderId.value === FOLLOW_PROVIDER_ID) {
    return MODEL_COLUMN_LABEL
  }
  for (const bucket of providerBuckets.value) {
    if (bucket.id === browseProviderId.value) {
      return bucket.label
    }
  }
  return MODEL_COLUMN_LABEL
})

const canOpen = computed(() => {
  if (props.disabled) {
    return false
  }
  if (props.loading) {
    return false
  }
  return eligibleModels.value.length > 0
})

watch(
  () => props.modelValue,
  () => {
    syncBrowseFromSelection()
  },
  { immediate: true },
)

watch(open, (show) => {
  if (show) {
    syncBrowseFromSelection()
  }
})

watch(
  providerBuckets,
  (buckets) => {
    if (browseProviderId.value !== '') {
      return
    }
    if (buckets.length === 0) {
      return
    }
    browseProviderId.value = buckets[0].id
  },
  { immediate: true },
)

function syncBrowseFromSelection(): void {
  if (props.modelValue === FOLLOW_DEFAULT_VALUE) {
    browseProviderId.value = FOLLOW_PROVIDER_ID
    return
  }
  const model = selectedModel.value
  if (model == null) {
    if (providerBuckets.value.length > 0 && browseProviderId.value === '') {
      browseProviderId.value = providerBuckets.value[0].id
    }
    return
  }
  let key = model.providerId
  if (key == null || key === '') {
    key = NONE_PROVIDER_ID
  }
  browseProviderId.value = key
}

function modelDisplayName(model: LlmModel): string {
  if (model.name != null && model.name !== '') {
    return model.name
  }
  if (model.model != null && model.model !== '') {
    return model.model
  }
  return model.id
}

function onShowUpdate(show: boolean): void {
  if (!canOpen.value) {
    open.value = false
    return
  }
  open.value = show
}

function selectFollowProvider(): void {
  browseProviderId.value = FOLLOW_PROVIDER_ID
}

function confirmFollowDefault(): void {
  emit('update:modelValue', FOLLOW_DEFAULT_VALUE)
  open.value = false
}

function selectProvider(providerId: string): void {
  browseProviderId.value = providerId
}

function selectModel(modelId: string): void {
  emit('update:modelValue', modelId)
  open.value = false
}

function isSelectedModel(modelId: string): boolean {
  return props.modelValue === modelId
}

function isProviderSelected(providerId: string): boolean {
  const model = selectedModel.value
  if (model == null) {
    return false
  }
  let key = model.providerId
  if (key == null || key === '') {
    key = NONE_PROVIDER_ID
  }
  return key === providerId
}
</script>

<template>
  <NPopover
    :show="open"
    placement="top-end"
    trigger="click"
    :disabled="!canOpen"
    :show-arrow="false"
    raw
    class="session-model-picker-popover"
    @update:show="onShowUpdate"
  >
    <template #trigger>
      <button
        type="button"
        class="model-picker-trigger"
        :class="{ 'is-disabled': !canOpen, 'is-open': open }"
        :disabled="!canOpen"
        role="combobox"
        :aria-expanded="open"
        aria-haspopup="dialog"
        :title="triggerTitle"
      >
        <NSpin v-if="loading" :size="12" />
        <span v-if="triggerParts != null" class="model-picker-trigger-text">
          <span class="model-picker-trigger-provider">{{ triggerParts.provider }}</span>
          <span class="model-picker-trigger-sep" aria-hidden="true">·</span>
          <span class="model-picker-trigger-model">{{ triggerParts.model }}</span>
        </span>
        <span v-else class="model-picker-trigger-text model-picker-trigger-fallback">
          {{ triggerFallback }}
        </span>
        <svg
          class="model-picker-chevron"
          viewBox="0 0 24 24"
          width="12"
          height="12"
          fill="none"
          stroke="currentColor"
          stroke-width="2.25"
          stroke-linecap="round"
          stroke-linejoin="round"
          aria-hidden="true"
        >
          <path d="m6 9 6 6 6-6" />
        </svg>
      </button>
    </template>

    <div class="model-picker-panel" role="dialog" aria-label="选择对话模型">
      <div class="model-picker-grid">
        <div class="model-picker-col model-picker-providers">
          <div class="model-picker-col-title">{{ PROVIDER_COLUMN_LABEL }}</div>
          <div class="model-picker-list">
            <button
              type="button"
              class="model-picker-item"
              :class="{
                'is-browsing': browseProviderId === FOLLOW_PROVIDER_ID,
                'is-chosen': isFollowDefault,
              }"
              @click="selectFollowProvider"
            >
              <span class="model-picker-item-label">{{ FOLLOW_DEFAULT_SHORT }}</span>
              <svg
                v-if="isFollowDefault"
                class="model-picker-check"
                viewBox="0 0 24 24"
                width="14"
                height="14"
                fill="none"
                stroke="currentColor"
                stroke-width="2.5"
                stroke-linecap="round"
                stroke-linejoin="round"
                aria-hidden="true"
              >
                <path d="M20 6 9 17l-5-5" />
              </svg>
            </button>
            <button
              v-for="bucket in providerBuckets"
              :key="bucket.id"
              type="button"
              class="model-picker-item"
              :class="{
                'is-browsing': browseProviderId === bucket.id,
                'is-chosen': isProviderSelected(bucket.id),
              }"
              @click="selectProvider(bucket.id)"
            >
              <span class="model-picker-item-label">{{ bucket.label }}</span>
              <svg
                v-if="isProviderSelected(bucket.id)"
                class="model-picker-check"
                viewBox="0 0 24 24"
                width="14"
                height="14"
                fill="none"
                stroke="currentColor"
                stroke-width="2.5"
                stroke-linecap="round"
                stroke-linejoin="round"
                aria-hidden="true"
              >
                <path d="M20 6 9 17l-5-5" />
              </svg>
            </button>
          </div>
        </div>

        <div class="model-picker-col model-picker-models">
          <div class="model-picker-col-title">{{ browseProviderLabel }}</div>
          <div class="model-picker-list">
            <template v-if="browseProviderId === FOLLOW_PROVIDER_ID">
              <button
                type="button"
                class="model-picker-item"
                :class="{ 'is-chosen': isFollowDefault }"
                @click="confirmFollowDefault"
              >
                <span class="model-picker-item-stack">
                  <span class="model-picker-item-label">{{ FOLLOW_DEFAULT_LABEL }}</span>
                  <span class="model-picker-item-sub">跟随系统别名 default</span>
                </span>
                <svg
                  v-if="isFollowDefault"
                  class="model-picker-check"
                  viewBox="0 0 24 24"
                  width="14"
                  height="14"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2.5"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  aria-hidden="true"
                >
                  <path d="M20 6 9 17l-5-5" />
                </svg>
              </button>
            </template>
            <template v-else>
              <button
                v-for="m in browseModels"
                :key="m.id"
                type="button"
                class="model-picker-item"
                :class="{ 'is-chosen': isSelectedModel(m.id) }"
                @click="selectModel(m.id)"
              >
                <span class="model-picker-item-label">
                  {{ modelDisplayName(m) }}<span v-if="m.vision === true" class="model-picker-vision">{{ VISION_MODEL_MARK }}</span>
                </span>
                <svg
                  v-if="isSelectedModel(m.id)"
                  class="model-picker-check"
                  viewBox="0 0 24 24"
                  width="14"
                  height="14"
                  fill="none"
                  stroke="currentColor"
                  stroke-width="2.5"
                  stroke-linecap="round"
                  stroke-linejoin="round"
                  aria-hidden="true"
                >
                  <path d="M20 6 9 17l-5-5" />
                </svg>
              </button>
              <p v-if="browseModels.length === 0" class="model-picker-hint">该供应商下暂无可用对话模型</p>
            </template>
          </div>
        </div>
      </div>
    </div>
  </NPopover>
</template>

<style scoped>
.model-picker-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: flex-start;
  gap: 6px;
  box-sizing: border-box;
  width: max-content;
  max-width: min(28rem, calc(100vw - 6rem));
  min-width: 0;
  height: 34px;
  padding: 0 8px 0 12px;
  border: 1px solid transparent;
  border-radius: var(--vc-radius-pill);
  background: rgba(67, 72, 91, 0.06);
  color: #3d4450;
  font-size: 12px;
  font-weight: 500;
  line-height: 1.2;
  box-shadow: none;
  cursor: pointer;
  user-select: none;
  transition:
    background 0.15s ease,
    border-color 0.15s ease,
    color 0.15s ease;
}
.model-picker-trigger:hover:not(.is-disabled) {
  background: rgba(67, 72, 91, 0.1);
  color: #1f2937;
}
.model-picker-trigger:focus {
  outline: none;
}
.model-picker-trigger:focus-visible {
  border-color: rgba(var(--vc-accent-rgb, 37, 99, 235), 0.45);
  box-shadow: 0 0 0 3px var(--vc-accent-ring-md, rgba(37, 99, 235, 0.2));
}
.model-picker-trigger.is-open {
  background: rgba(67, 72, 91, 0.12);
  color: #111827;
}
.model-picker-trigger.is-disabled {
  opacity: 0.45;
  cursor: not-allowed;
  pointer-events: none;
}
.model-picker-trigger-text {
  display: inline-flex;
  min-width: 0;
  flex: 0 1 auto;
  align-items: center;
  gap: 5px;
  overflow: hidden;
}
.model-picker-trigger-provider,
.model-picker-trigger-fallback {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.model-picker-trigger-provider {
  flex: 0 1 auto;
  max-width: 4.2rem;
  min-width: 0;
  color: #8b919a;
  font-weight: 500;
}
.model-picker-trigger-sep {
  flex-shrink: 0;
  color: #c0c4cc;
}
.model-picker-trigger-model {
  flex: 0 0 auto;
  color: #2f3542;
  font-weight: 600;
  white-space: nowrap;
}
.model-picker-trigger-fallback {
  flex: 0 1 auto;
  min-width: 0;
  color: #8b919a;
  font-weight: 500;
}
.model-picker-chevron {
  flex-shrink: 0;
  width: 12px;
  height: 12px;
  color: #a0a5ad;
  transition: transform 0.15s ease, color 0.15s ease;
}
.model-picker-trigger:hover:not(.is-disabled) .model-picker-chevron,
.model-picker-trigger.is-open .model-picker-chevron {
  color: #6b7280;
}
.model-picker-trigger.is-open .model-picker-chevron {
  transform: rotate(180deg);
}

.model-picker-panel {
  width: min(28rem, calc(100vw - 24px));
  padding: 6px;
  border: 1px solid #e8eaee;
  border-radius: var(--vc-radius-card);
  background: #fff;
  box-shadow:
    0 0 0 1px rgba(15, 23, 42, 0.02),
    0 10px 28px rgba(15, 23, 42, 0.1),
    0 2px 6px rgba(15, 23, 42, 0.04);
}
.model-picker-grid {
  display: grid;
  grid-template-columns: 9.5rem minmax(0, 1fr);
  gap: 0;
  height: min(50vh, 22rem);
  max-height: min(50vh, 22rem);
  min-height: 0;
}
.model-picker-col {
  display: flex;
  min-width: 0;
  min-height: 0;
  flex-direction: column;
  overflow: hidden;
  padding: 6px;
}
.model-picker-providers {
  background: #f7f8fa;
  border-radius: var(--vc-radius-control);
}
.model-picker-models {
  padding-left: 10px;
}
.model-picker-col-title {
  flex-shrink: 0;
  padding: 2px 8px 8px;
  color: #8b919a;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
  line-height: 1.3;
}
.model-picker-list {
  display: grid;
  flex: 1;
  min-height: 0;
  align-content: start;
  gap: 2px;
  overflow-y: auto;
  padding-right: 2px;
  scrollbar-width: thin;
  scrollbar-color: #d4d7dd transparent;
}
.model-picker-item {
  display: flex;
  min-width: 0;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-height: 2rem;
  padding: 6px 10px;
  border: 0;
  border-radius: var(--vc-radius-control);
  background: transparent;
  color: #5c6570;
  font-size: 12px;
  line-height: 1.35;
  text-align: left;
  cursor: pointer;
  transition: background 0.12s ease, color 0.12s ease;
}
.model-picker-item:hover {
  background: rgba(15, 23, 42, 0.05);
  color: #1f2937;
}
.model-picker-providers .model-picker-item.is-browsing {
  background: #fff;
  color: #111827;
  box-shadow: 0 0 0 1px rgba(15, 23, 42, 0.06);
}
.model-picker-item.is-chosen {
  color: #111827;
  font-weight: 550;
}
.model-picker-models .model-picker-item.is-chosen {
  background: var(--vc-accent-wash-lg, rgba(37, 99, 235, 0.09));
  color: var(--vc-accent, #2563eb);
}
.model-picker-models .model-picker-item.is-chosen:hover {
  background: var(--vc-accent-wash-lg, rgba(37, 99, 235, 0.12));
  color: var(--vc-accent, #2563eb);
}
.model-picker-item-stack {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 1px;
}
.model-picker-item-label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-weight: inherit;
}
.model-picker-item-sub {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #9aa3ad;
  font-size: 11px;
  font-weight: 400;
  line-height: 1.3;
}
.model-picker-item.is-chosen .model-picker-item-sub {
  color: color-mix(in srgb, var(--vc-accent, #2563eb) 65%, #9aa3ad);
}
.model-picker-vision {
  margin-left: 2px;
  opacity: 0.75;
}
.model-picker-check {
  flex-shrink: 0;
  width: 14px;
  height: 14px;
  color: var(--vc-accent, #2563eb);
  opacity: 0.95;
}
.model-picker-providers .model-picker-check {
  opacity: 0.7;
}
.model-picker-hint {
  margin: 0;
  padding: 10px 10px;
  color: #9aa3ad;
  font-size: 12px;
  line-height: 1.5;
}

@media (max-width: 640px) {
  .model-picker-grid {
    grid-template-columns: 1fr;
    height: auto;
    max-height: min(70vh, 28rem);
  }
  .model-picker-providers {
    max-height: 9.5rem;
  }
  .model-picker-models {
    padding-left: 6px;
    padding-top: 4px;
    border-top: 1px solid #eef0f3;
    margin-top: 4px;
  }
}
</style>
