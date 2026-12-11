<script setup lang="ts">
import type { AgentDefinitionItem } from '@/api/agentDefinitions'
import { NInput, NPopover, NSpin } from 'naive-ui'
import { computed, ref, watch } from 'vue'

const PANEL_WIDTH_PX = 260
const PANEL_MAX_HEIGHT_PX = 420
const TRIGGER_SPIN_SIZE = 12
const CHEVRON_ICON_PX = 12
const CHECK_ICON_PX = 14
const PLACEHOLDER_DEFAULT = '选择智能助手'
const SEARCH_PLACEHOLDER = '搜索智能体'
const EMPTY_HINT = '暂无可用智能体'
const EMPTY_FILTER_HINT = '没有匹配的智能体'
const CREATE_LABEL = '新建智能体'
const EDIT_LABEL = '编辑智能体'
const ACTION_ICON_PX = 15

const props = withDefaults(
  defineProps<{
    /** 当前选用的 agentId；undefined / '' = 未选 */
    modelValue: string | undefined
    agents: AgentDefinitionItem[]
    disabled?: boolean
    loading?: boolean
    /** 是否展示底部「编辑 / 新建」 */
    canManage?: boolean
    placeholder?: string
  }>(),
  {
    disabled: false,
    loading: false,
    canManage: false,
    placeholder: PLACEHOLDER_DEFAULT,
  },
)

const emit = defineEmits<{
  'update:modelValue': [value: string | undefined]
  manage: []
  create: []
  edit: [agentId: string]
}>()

const open = ref(false)
const searchQuery = ref('')

function isUnsetAgentId(id: string | undefined): id is undefined | '' {
  return id == null || id === ''
}

function agentMatchesKeyword(agent: AgentDefinitionItem, keyword: string): boolean {
  if (keyword === '') {
    return true
  }
  const name = agent.name.toLowerCase()
  const agentId = agent.agentId.toLowerCase()
  if (name.includes(keyword) || agentId.includes(keyword)) {
    return true
  }
  if (agent.description == null) {
    return false
  }
  return agent.description.toLowerCase().includes(keyword)
}

function closePopover(): void {
  open.value = false
}

const selectedAgent = computed((): AgentDefinitionItem | null => {
  const id = props.modelValue
  if (isUnsetAgentId(id)) {
    return null
  }
  for (const a of props.agents) {
    if (a.agentId === id) {
      return a
    }
  }
  return null
})

const triggerLabel = computed(() => {
  const agent = selectedAgent.value
  if (agent != null) {
    return agent.name
  }
  const id = props.modelValue
  if (!isUnsetAgentId(id)) {
    return id
  }
  return props.placeholder
})

const hasSelection = computed(() => {
  return !isUnsetAgentId(props.modelValue)
})

const filteredAgents = computed((): AgentDefinitionItem[] => {
  const keyword = searchQuery.value.trim().toLowerCase()
  const result: AgentDefinitionItem[] = []
  for (const a of props.agents) {
    if (agentMatchesKeyword(a, keyword)) {
      result.push(a)
    }
  }
  return result
})

const emptyHint = computed(() => {
  if (props.agents.length === 0) {
    return EMPTY_HINT
  }
  return EMPTY_FILTER_HINT
})

const canOpen = computed(() => {
  if (props.disabled) {
    return false
  }
  if (props.loading) {
    return false
  }
  return true
})

watch(open, (show) => {
  if (!show) {
    searchQuery.value = ''
  }
})

function onShowUpdate(show: boolean): void {
  if (!canOpen.value) {
    open.value = false
    return
  }
  open.value = show
}

function selectAgent(agentId: string): void {
  emit('update:modelValue', agentId)
  closePopover()
}

function isSelected(agentId: string): boolean {
  return props.modelValue === agentId
}

function onCreate(): void {
  closePopover()
  emit('create')
}

/** 已选则进编辑页；未选则进智能体管理（对齐语析「编辑智能体」入口） */
function onEdit(): void {
  closePopover()
  const id = props.modelValue
  if (isUnsetAgentId(id)) {
    emit('manage')
    return
  }
  emit('edit', id)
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
    class="session-agent-picker-popover"
    @update:show="onShowUpdate"
  >
    <template #trigger>
      <button
        type="button"
        class="agent-picker-trigger"
        :class="{ 'is-disabled': !canOpen, 'is-open': open, 'is-selected': hasSelection }"
        :disabled="!canOpen"
        role="combobox"
        :aria-expanded="open"
        aria-haspopup="dialog"
        :aria-label="triggerLabel"
        :title="triggerLabel"
      >
        <NSpin v-if="loading" :size="TRIGGER_SPIN_SIZE" />
        <span class="agent-picker-trigger-text">{{ triggerLabel }}</span>
        <svg
          class="agent-picker-chevron"
          viewBox="0 0 24 24"
          :width="CHEVRON_ICON_PX"
          :height="CHEVRON_ICON_PX"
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

    <div
      class="agent-picker-panel"
      role="dialog"
      aria-label="选择智能体"
      :style="{ width: `${PANEL_WIDTH_PX}px`, maxHeight: `${PANEL_MAX_HEIGHT_PX}px` }"
    >
      <div class="agent-picker-search">
        <NInput
          v-model:value="searchQuery"
          size="small"
          clearable
          :placeholder="SEARCH_PLACEHOLDER"
          aria-label="搜索智能体"
        />
      </div>
      <div class="agent-picker-list">
        <button
          v-for="a in filteredAgents"
          :key="a.agentId"
          type="button"
          class="agent-picker-item"
          :class="{ 'is-chosen': isSelected(a.agentId) }"
          @click="selectAgent(a.agentId)"
        >
          <span class="agent-picker-item-stack">
            <span class="agent-picker-item-label">{{ a.name }}</span>
            <span v-if="a.description" class="agent-picker-item-sub">{{ a.description }}</span>
          </span>
          <svg
            v-if="isSelected(a.agentId)"
            class="agent-picker-check"
            viewBox="0 0 24 24"
            :width="CHECK_ICON_PX"
            :height="CHECK_ICON_PX"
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
        <p v-if="filteredAgents.length === 0" class="agent-picker-hint">{{ emptyHint }}</p>
      </div>
      <div v-if="canManage" class="agent-picker-actions">
        <button type="button" class="agent-picker-action" @click="onEdit">
          <svg
            class="agent-picker-action-icon"
            viewBox="0 0 24 24"
            :width="ACTION_ICON_PX"
            :height="ACTION_ICON_PX"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
          >
            <path d="M20 7h-9" />
            <path d="M14 17H5" />
            <circle cx="17" cy="17" r="3" />
            <circle cx="7" cy="7" r="3" />
          </svg>
          <span class="agent-picker-action-label">{{ EDIT_LABEL }}</span>
        </button>
        <button type="button" class="agent-picker-action" @click="onCreate">
          <svg
            class="agent-picker-action-icon"
            viewBox="0 0 24 24"
            :width="ACTION_ICON_PX"
            :height="ACTION_ICON_PX"
            fill="none"
            stroke="currentColor"
            stroke-width="2"
            stroke-linecap="round"
            stroke-linejoin="round"
            aria-hidden="true"
          >
            <path d="M5 12h14" />
            <path d="M12 5v14" />
          </svg>
          <span class="agent-picker-action-label">{{ CREATE_LABEL }}</span>
        </button>
      </div>
    </div>
  </NPopover>
</template>

<style scoped>
.agent-picker-trigger {
  display: inline-flex;
  align-items: center;
  justify-content: flex-start;
  gap: 6px;
  box-sizing: border-box;
  width: max-content;
  max-width: min(14rem, calc(100vw - 6rem));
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
  cursor: pointer;
  user-select: none;
  transition:
    background 0.15s ease,
    border-color 0.15s ease,
    color 0.15s ease;
}
.agent-picker-trigger:hover:not(.is-disabled) {
  background: rgba(67, 72, 91, 0.1);
  color: #1f2937;
}
.agent-picker-trigger:focus {
  outline: none;
}
.agent-picker-trigger:focus-visible {
  border-color: rgba(var(--vc-accent-rgb, 37, 99, 235), 0.45);
  box-shadow: 0 0 0 3px var(--vc-accent-ring-md, rgba(37, 99, 235, 0.2));
}
.agent-picker-trigger.is-open,
.agent-picker-trigger.is-selected {
  background: rgba(67, 72, 91, 0.12);
  color: #111827;
}
.agent-picker-trigger.is-selected .agent-picker-trigger-text {
  font-weight: 600;
}
.agent-picker-trigger.is-disabled {
  opacity: 0.45;
  cursor: not-allowed;
  pointer-events: none;
}
.agent-picker-trigger-text {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.agent-picker-chevron {
  flex-shrink: 0;
  width: 12px;
  height: 12px;
  color: #a0a5ad;
  transition:
    transform 0.15s ease,
    color 0.15s ease;
}
.agent-picker-trigger:hover:not(.is-disabled) .agent-picker-chevron,
.agent-picker-trigger.is-open .agent-picker-chevron {
  color: #6b7280;
}
.agent-picker-trigger.is-open .agent-picker-chevron {
  transform: rotate(180deg);
}

.agent-picker-panel {
  display: flex;
  flex-direction: column;
  min-height: 0;
  overflow: hidden;
  padding: 8px;
  border: 1px solid #e8eaee;
  border-radius: var(--vc-radius-card);
  background: #fff;
  box-shadow:
    0 0 0 1px rgba(15, 23, 42, 0.02),
    0 10px 28px rgba(15, 23, 42, 0.1),
    0 2px 6px rgba(15, 23, 42, 0.04);
}
.agent-picker-search {
  flex-shrink: 0;
  margin-bottom: 6px;
}
.agent-picker-list {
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
.agent-picker-item {
  display: flex;
  min-width: 0;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-height: 2rem;
  padding: 8px 10px;
  border: 0;
  border-radius: var(--vc-radius-control);
  background: transparent;
  color: #5c6570;
  font-size: 12px;
  line-height: 1.35;
  text-align: left;
  cursor: pointer;
  transition:
    background 0.12s ease,
    color 0.12s ease;
}
.agent-picker-item:hover {
  background: rgba(15, 23, 42, 0.05);
  color: #1f2937;
}
.agent-picker-item.is-chosen {
  background: var(--vc-accent-wash-lg, rgba(37, 99, 235, 0.09));
  color: var(--vc-accent, #2563eb);
  font-weight: 550;
}
.agent-picker-item.is-chosen:hover {
  background: var(--vc-accent-wash-lg, rgba(37, 99, 235, 0.12));
}
.agent-picker-item-stack {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 1px;
}
.agent-picker-item-label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.agent-picker-item-sub {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #9aa3ad;
  font-size: 11px;
  font-weight: 400;
  line-height: 1.3;
}
.agent-picker-item.is-chosen .agent-picker-item-sub {
  color: color-mix(in srgb, var(--vc-accent, #2563eb) 65%, #9aa3ad);
}
.agent-picker-check {
  flex-shrink: 0;
  width: 14px;
  height: 14px;
  color: var(--vc-accent, #2563eb);
}
.agent-picker-hint {
  margin: 0;
  padding: 12px 10px;
  color: #9aa3ad;
  font-size: 12px;
  line-height: 1.5;
}
.agent-picker-actions {
  display: grid;
  flex-shrink: 0;
  gap: 2px;
  margin-top: 6px;
  padding-top: 8px;
  border-top: 1px solid #eef0f3;
}
.agent-picker-action {
  display: flex;
  min-width: 0;
  align-items: center;
  gap: 8px;
  min-height: 2rem;
  padding: 8px 10px;
  border: 0;
  border-radius: var(--vc-radius-control);
  background: transparent;
  color: #5c6570;
  font-size: 12px;
  font-weight: 500;
  line-height: 1.35;
  text-align: left;
  cursor: pointer;
  transition:
    background 0.12s ease,
    color 0.12s ease;
}
.agent-picker-action:hover {
  background: rgba(15, 23, 42, 0.05);
  color: #111827;
}
.agent-picker-action-icon {
  flex-shrink: 0;
  color: #8b919a;
}
.agent-picker-action:hover .agent-picker-action-icon {
  color: #5c6570;
}
.agent-picker-action-label {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
</style>
