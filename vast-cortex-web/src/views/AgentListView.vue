<script setup lang="ts">
import {
  deleteAgentDefinition,
  listAgentDefinitions,
  listEnabledAgentDefinitions,
  updateAgentDefinition,
  type AgentDefinitionItem,
} from '@/api/agentDefinitions'
import { isDockerSandboxMode } from '@/utils/agentSandboxConfig'
import { ApiError } from '@/api/http'
import AgentApiDocsDrawer from '@/components/AgentApiDocsDrawer.vue'
import AgentDefinitionFormModal from '@/components/AgentDefinitionFormModal.vue'
import DashboardPage from '@/components/DashboardPage.vue'
import { useAuthStore } from '@/stores/auth'
import { Plus, Search } from '@vicons/tabler'
import { NButton, NDropdown, NIcon, NInput, NSwitch, useDialog, useMessage } from 'naive-ui'
import type { DropdownOption } from 'naive-ui'
import { computed, h, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'

const router = useRouter()
const auth = useAuthStore()
const message = useMessage()
const dialog = useDialog()

const EMPTY_CUSTOM_HINT = '暂无自建智能体'
const EMPTY_CUSTOM_FILTER_HINT = '没有匹配的自建智能体'
const NO_DESCRIPTION = '暂无描述'
const API_DOCS_LABEL = 'API 接入'
const CARD_ICON_PX = 18
const MORE_ICON_PX = 18
const CHAT_ENTRY_CHEVRON_PX = 14
const MENU_EDIT = 'edit'
const MENU_DELETE = 'delete'

const searchQuery = ref('')
const customAgents = ref<AgentDefinitionItem[]>([])
const customLoading = ref(false)
const formModalRef = ref<InstanceType<typeof AgentDefinitionFormModal> | null>(null)
/** 正在启停的 agentId，用于开关 loading */
const togglingAgentId = ref<string | null>(null)
/** 卡片「更多」菜单打开中的 agentId */
const cardMenuOpenId = ref<string | null>(null)

const canManageCustom = computed(() => auth.isAdminOrAbove)

const customCardMenuOptions: DropdownOption[] = [
  { label: '编辑', key: MENU_EDIT },
  {
    label: () => h('span', { class: 'agent-card-menu-danger' }, '删除'),
    key: MENU_DELETE,
  },
]

const apiDocsShow = ref(false)
const apiDocsAgentId = ref('')
const apiDocsEnabled = ref(true)

function openApiDocs(agent: AgentDefinitionItem) {
  apiDocsAgentId.value = agent.agentId
  apiDocsEnabled.value = agent.enabled !== false
  apiDocsShow.value = true
}

function normalizeSearch(raw: string): string {
  return raw.trim().toLowerCase()
}

function matchesKeyword(parts: Array<string | undefined | null>, keyword: string): boolean {
  if (keyword === '') {
    return true
  }
  for (const part of parts) {
    if (part == null || part === '') {
      continue
    }
    if (part.toLowerCase().includes(keyword)) {
      return true
    }
  }
  return false
}

const filteredCustom = computed<AgentDefinitionItem[]>(() => {
  const keyword = normalizeSearch(searchQuery.value)
  const list: AgentDefinitionItem[] = []
  for (const a of customAgents.value) {
    if (!matchesKeyword([a.name, a.agentId, a.description], keyword)) {
      continue
    }
    list.push(a)
  }
  return list
})

function goChatAgent(agentId: string): void {
  void router.push({ path: '/agents/chat', query: { agent: agentId } })
}

function goEditAgent(agentId: string): void {
  void router.push({ name: 'agent-definition-edit', params: { agentId } })
}

function onCustomCardClick(agent: AgentDefinitionItem): void {
  if (canManageCustom.value) {
    goEditAgent(agent.agentId)
    return
  }
  if (agent.enabled) {
    goChatAgent(agent.agentId)
  }
}

async function loadCustomAgents(): Promise<void> {
  customLoading.value = true
  try {
    if (canManageCustom.value) {
      customAgents.value = await listAgentDefinitions()
    } else {
      customAgents.value = await listEnabledAgentDefinitions()
    }
  } catch (err) {
    customAgents.value = []
    if (canManageCustom.value) {
      message.error(err instanceof Error ? err.message : '加载自建智能体失败')
    }
  } finally {
    customLoading.value = false
  }
}

async function refreshAll(): Promise<void> {
  await loadCustomAgents()
}

function openCreate(): void {
  void formModalRef.value?.openCreate()
}

async function onToggleEnabled(agent: AgentDefinitionItem, next: boolean): Promise<void> {
  if (!canManageCustom.value) {
    return
  }
  if (next === agent.enabled) {
    return
  }
  togglingAgentId.value = agent.agentId
  try {
    await updateAgentDefinition(agent.agentId, { enabled: next })
    message.success(next ? '已启用' : '已停用')
    await loadCustomAgents()
  } catch (err) {
    if (err instanceof ApiError) {
      message.error(err.message)
    } else {
      message.error(err instanceof Error ? err.message : '启停失败')
    }
    await loadCustomAgents()
  } finally {
    togglingAgentId.value = null
  }
}

function confirmDeleteAgent(agent: AgentDefinitionItem): void {
  if (!canManageCustom.value) {
    return
  }
  dialog.warning({
    title: '删除智能体',
    content: `确认删除「${agent.name}」？已绑定该智能体的会话仍可按快照续聊，但无法再新建。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: () => {
      void deleteAgentDefinition(agent.agentId)
        .then(async () => {
          message.success('已删除')
          await loadCustomAgents()
        })
        .catch((err: unknown) => {
          if (err instanceof ApiError) {
            message.error(err.message)
            return
          }
          message.error(err instanceof Error ? err.message : '删除失败')
        })
    },
  })
}

function onCustomCardMenuShow(show: boolean, agentId: string): void {
  if (show) {
    cardMenuOpenId.value = agentId
    return
  }
  if (cardMenuOpenId.value === agentId) {
    cardMenuOpenId.value = null
  }
}

function onCustomCardMenuSelect(key: string | number, agent: AgentDefinitionItem): void {
  if (key === MENU_EDIT) {
    goEditAgent(agent.agentId)
    return
  }
  if (key === MENU_DELETE) {
    confirmDeleteAgent(agent)
  }
}

onMounted(() => {
  void refreshAll()
})
</script>

<template>
  <DashboardPage
    title="智能体管理"
    description="管理自建编排智能体，点卡片进入对话或编辑配置。"
  >
    <template #actions>
      <NInput
        v-model:value="searchQuery"
        clearable
        size="medium"
        placeholder="搜索智能体…"
        class="agents-search"
      >
        <template #prefix>
          <NIcon :component="Search" :size="16" class="agents-search-icon" />
        </template>
      </NInput>
      <NButton v-if="canManageCustom" type="primary" size="medium" @click="openCreate">
        <template #icon>
          <NIcon :component="Plus" />
        </template>
        新增智能体
      </NButton>
    </template>

    <section class="agent-section" aria-labelledby="custom-agents-heading">
      <header class="agent-section-head">
        <h2 id="custom-agents-heading" class="agent-section-title">
          自建智能体
          <span class="agent-section-count">{{ filteredCustom.length }}</span>
        </h2>
        <p class="agent-section-desc">自定义编排智能体，可配置模型与 Skill</p>
      </header>
      <div v-if="filteredCustom.length === 0" class="agent-empty">
        <template v-if="searchQuery.trim() !== ''">
          {{ EMPTY_CUSTOM_FILTER_HINT }}
        </template>
        <template v-else>
          {{ EMPTY_CUSTOM_HINT }}
          <button
            v-if="canManageCustom"
            type="button"
            class="agent-empty-link"
            @click="openCreate"
          >
            新增智能体
          </button>
        </template>
      </div>
      <div v-else class="agent-grid">
        <div
          v-for="agent in filteredCustom"
          :key="agent.agentId"
          class="agent-card agent-card-custom"
          :class="{
            'agent-card-disabled': !agent.enabled,
            'menu-open': cardMenuOpenId === agent.agentId,
          }"
          role="button"
          tabindex="0"
          @click="onCustomCardClick(agent)"
          @keyup.enter="onCustomCardClick(agent)"
        >
          <div class="agent-card-header">
            <span class="agent-card-icon" data-icon="custom" aria-hidden="true">
              <svg
                viewBox="0 0 24 24"
                :width="CARD_ICON_PX"
                :height="CARD_ICON_PX"
                fill="none"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
                stroke-linejoin="round"
              >
                <path d="M11.017 2.814a1 1 0 0 1 1.966 0l1.22 4.684a1 1 0 0 0 .949.683h4.908a1 1 0 0 1 .592 1.806l-3.97 2.888a1 1 0 0 0-.363 1.118l1.52 4.674a1 1 0 0 1-1.54 1.118l-3.97-2.888a1 1 0 0 0-1.176 0l-3.97 2.888a1 1 0 0 1-1.54-1.118l1.52-4.674a1 1 0 0 0-.363-1.118L2.35 9.987a1 1 0 0 1 .592-1.806h4.908a1 1 0 0 0 .95-.683z" />
              </svg>
            </span>
            <div class="agent-card-heading-text">
              <div class="agent-card-title-line">
                <div class="agent-card-title-cluster">
                  <div class="agent-card-title">{{ agent.name }}</div>
                  <span
                    v-if="isDockerSandboxMode(agent.config?.sandbox?.mode ?? agent.sandboxMode)"
                    class="vc-badge vc-badge-info"
                  >Docker 沙盒</span>
                  <button
                    type="button"
                    class="agent-card-api-docs"
                    @click.stop="openApiDocs(agent)"
                  >
                    {{ API_DOCS_LABEL }}
                  </button>
                </div>
                <div
                  v-if="canManageCustom"
                  class="agent-card-switch"
                  @click.stop
                >
                  <NSwitch
                    size="small"
                    :value="agent.enabled"
                    :loading="togglingAgentId === agent.agentId"
                    :aria-label="agent.enabled ? '停用智能体' : '启用智能体'"
                    @update:value="(v) => onToggleEnabled(agent, v)"
                  />
                </div>
              </div>
              <div class="agent-card-subtitle">{{ agent.agentId }}</div>
            </div>
          </div>
          <div
            class="agent-card-hint"
            :title="agent.description != null && agent.description !== '' ? agent.description : undefined"
          >
            {{ agent.description != null && agent.description !== '' ? agent.description : NO_DESCRIPTION }}
          </div>
          <div class="agent-card-actions">
            <button
              type="button"
              class="agent-chat-entry"
              :disabled="!agent.enabled"
              :class="{ 'agent-chat-entry-disabled': !agent.enabled }"
              @click.stop="goChatAgent(agent.agentId)"
            >
              <span>去对话</span>
              <svg
                xmlns="http://www.w3.org/2000/svg"
                :width="CHAT_ENTRY_CHEVRON_PX"
                :height="CHAT_ENTRY_CHEVRON_PX"
                viewBox="0 0 24 24"
                fill="none"
                stroke="currentColor"
                stroke-width="2"
                stroke-linecap="round"
                stroke-linejoin="round"
                aria-hidden="true"
              >
                <path d="m9 18 6-6-6-6" />
              </svg>
            </button>
            <div
              v-if="canManageCustom"
              class="card-more-action"
              @click.stop
            >
              <NDropdown
                trigger="click"
                placement="top-end"
                :options="customCardMenuOptions"
                @select="(key) => onCustomCardMenuSelect(key, agent)"
                @update:show="(show) => onCustomCardMenuShow(show, agent.agentId)"
              >
                <button
                  type="button"
                  class="card-icon-action"
                  aria-label="更多操作"
                >
                  <svg
                    xmlns="http://www.w3.org/2000/svg"
                    :width="MORE_ICON_PX"
                    :height="MORE_ICON_PX"
                    viewBox="0 0 24 24"
                    fill="none"
                    stroke="currentColor"
                    stroke-width="2"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                    aria-hidden="true"
                  >
                    <circle cx="12" cy="12" r="1" />
                    <circle cx="19" cy="12" r="1" />
                    <circle cx="5" cy="12" r="1" />
                  </svg>
                </button>
              </NDropdown>
            </div>
          </div>
        </div>
      </div>
    </section>

    <AgentDefinitionFormModal
      ref="formModalRef"
      :can-write="canManageCustom"
      @saved="loadCustomAgents"
    />
    <AgentApiDocsDrawer
      v-model:show="apiDocsShow"
      :agent-id="apiDocsAgentId"
      :enabled="apiDocsEnabled"
    />
  </DashboardPage>
</template>

<style scoped>
.agents-search {
  width: min(240px, 42vw);
  /* 与同排 NButton medium 对齐 */
  --n-height: 34px;
}
.agents-search-icon {
  color: #8b909a;
}
.agent-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.agent-section-head {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.agent-section-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0;
  font-size: 15px;
  font-weight: 650;
  letter-spacing: -0.01em;
  line-height: 1.4;
  color: var(--vc-text-strong);
}
.agent-section-count {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  min-width: 1.5rem;
  height: 1.375rem;
  padding: 0 7px;
  border-radius: var(--vc-radius-pill);
  background: var(--vc-accent-wash-lg, rgba(37, 99, 235, 0.1));
  color: var(--vc-accent, #2563eb);
  font-size: 12px;
  font-weight: 650;
  font-variant-numeric: tabular-nums;
  line-height: 1;
}
.agent-section-desc {
  margin: 0;
  font-size: 13px;
  line-height: 1.45;
  color: #8b909a;
}
.agent-empty {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 28px 8px;
  font-size: 13px;
  color: #8b909a;
}
.agent-empty-link {
  border: 0;
  background: transparent;
  padding: 0;
  font: inherit;
  font-weight: 600;
  color: var(--vc-accent);
  cursor: pointer;
}
.agent-empty-link:hover {
  text-decoration: underline;
}
.agent-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 20px;
}
.agent-card {
  --agent-card-icon-size: 36px;
  --agent-card-icon-gap: 10px;
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 10px;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  padding: 18px;
  cursor: pointer;
  min-height: 168px;
  box-shadow: 0 1px 2px rgba(67, 72, 91, 0.03);
  transition:
    border-color 0.15s ease,
    box-shadow 0.15s ease,
    transform 0.15s ease;
}
.card-more-action {
  display: inline-flex;
  flex-shrink: 0;
  margin-left: auto;
}
.card-icon-action {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  padding: 0;
  border: 0;
  border-radius: var(--vc-radius-control);
  background: transparent;
  color: #8b909a;
  cursor: pointer;
}
.card-icon-action:hover,
.agent-card-custom.menu-open .card-icon-action {
  background: rgba(67, 72, 91, 0.08);
  color: var(--vc-text-strong);
}
.agent-card-title-cluster {
  display: flex;
  min-width: 0;
  flex: 1;
  align-items: center;
  gap: 8px;
}
.agent-card-api-docs {
  flex-shrink: 0;
  margin: 0;
  padding: 2px 8px;
  border: none;
  border-radius: var(--vc-radius-pill);
  background: var(--vc-accent-wash-lg, rgba(37, 99, 235, 0.1));
  color: var(--vc-accent, #2563eb);
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.4;
  cursor: pointer;
  white-space: nowrap;
}
.agent-card-api-docs:hover {
  background: var(--vc-accent, #2563eb);
  color: #fff;
}
.agent-card:hover,
.agent-card:focus-visible {
  border-color: #d7dbe2;
  box-shadow: 0 6px 16px rgba(67, 72, 91, 0.08);
  transform: translateY(-1px);
  outline: none;
}
.agent-card-unavailable,
.agent-card-disabled {
  background: #eef0f3;
  border-color: #dfe1e5;
  opacity: 0.92;
}
.agent-card-unavailable:hover,
.agent-card-unavailable:focus-visible,
.agent-card-disabled:hover,
.agent-card-disabled:focus-visible {
  border-color: #c9ccd2;
  background: #eef0f3;
  box-shadow: none;
  transform: none;
}
.agent-card-header {
  display: flex;
  align-items: center;
  gap: var(--agent-card-icon-gap);
}
.agent-card-heading-text {
  display: flex;
  min-width: 0;
  flex: 1;
  flex-direction: column;
  gap: 2px;
}
.agent-card-title-line {
  display: flex;
  min-width: 0;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}
.agent-card-icon {
  display: inline-flex;
  flex-shrink: 0;
  align-items: center;
  justify-content: center;
  box-sizing: border-box;
  width: var(--agent-card-icon-size);
  height: var(--agent-card-icon-size);
  border-radius: var(--vc-radius-control);
  border: 1px solid #e8eaee;
  background: #f8f9fb;
  color: #6b7280;
}
.agent-card-icon[data-icon='custom'] {
  background: rgba(124, 58, 237, 0.06);
  border-color: rgba(124, 58, 237, 0.14);
  color: #7c3aed;
}
.agent-card-unavailable .agent-card-icon,
.agent-card-disabled .agent-card-icon {
  background: #f3f4f6;
  border-color: #e5e7eb;
  color: #9ca3af;
}
.agent-card-title {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 15px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.agent-card-title-cluster .agent-card-title {
  flex: 0 1 auto;
}
.agent-card-switch {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
}
.agent-card-unavailable .agent-card-title,
.agent-card-disabled .agent-card-title {
  color: #6b7280;
}
.agent-card-subtitle {
  font-size: 12px;
  line-height: 1.4;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  color: #9aa0a8;
}
.agent-card-hint {
  display: -webkit-box;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  overflow: hidden;
  min-height: 2.6em;
  font-size: 13px;
  line-height: 1.5;
  color: #8b909a;
  flex: 1;
}
.agent-card-actions {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 2px 4px;
  margin-top: auto;
  padding-top: 12px;
  border-top: 1px solid #f0f1f3;
}
.agent-chat-entry {
  display: inline-flex;
  align-items: center;
  gap: 2px;
  border: 0;
  border-radius: var(--vc-radius-dense);
  background: transparent;
  padding: 4px 4px 4px 2px;
  font: inherit;
  font-size: 13px;
  font-weight: 500;
  line-height: 1.3;
  color: var(--vc-accent, #2563eb);
  cursor: pointer;
}
.agent-chat-entry:hover:not(:disabled) {
  background: rgba(37, 99, 235, 0.06);
}
.agent-chat-entry-disabled,
.agent-chat-entry:disabled {
  color: #a0a4ab;
  cursor: not-allowed;
}
.agent-chat-entry:disabled:hover {
  background: transparent;
}
</style>

<style>
.agent-card-menu-danger {
  color: #dc2626;
}
</style>
