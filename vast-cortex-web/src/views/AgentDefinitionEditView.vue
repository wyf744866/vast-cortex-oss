<script setup lang="ts">
import {
  getAgentDefinition,
  updateAgentDefinition,
  type AgentDefinitionConfig,
  type AgentDefinitionItem,
} from '@/api/agentDefinitions'
import {
  BUILTIN_TOOL_OPTIONS,
  defaultBuiltinSelection,
} from '@/agents/builtinCatalog'
import { listModels } from '@/api/models'
import { listProviders, type LlmProviderItem } from '@/api/providers'
import { listRemoteMcp, type RemoteMcpItem } from '@/api/remoteMcp'
import { listSkills } from '@/api/skills'
import AgentApiDocsDrawer from '@/components/AgentApiDocsDrawer.vue'
import AgentKnowledgeSection from '@/components/AgentKnowledgeSection.vue'
import AgentOtherConfigSection from '@/components/AgentOtherConfigSection.vue'
import AgentSandboxSection from '@/components/AgentSandboxSection.vue'
import { useAgentKnowledgeEditor } from '@/composables/useAgentKnowledgeEditor'
import DashboardPage from '@/components/DashboardPage.vue'
import DashboardPanel from '@/components/DashboardPanel.vue'
import { useAgentMcpCards } from '@/composables/useAgentMcpCards'
import type { LlmModel, SkillView } from '@/types/admin'
import {
  buildRuntimeWrite,
  defaultRuntimeForm,
  normalizeRuntimeRead,
} from '@/utils/agentRuntimeConfig'
import {
  buildSandboxWrite,
  defaultSandboxForm,
  normalizeSandboxRead,
  type AgentSandboxForm,
} from '@/utils/agentSandboxConfig'
import {
  NButton,
  NForm,
  NFormItem,
  NInput,
  NSelect,
  NSpin,
  NSwitch,
  useMessage,
  type SelectOption,
} from 'naive-ui'
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

const NONE_PROVIDER_LABEL = '未分组'
const FOLLOW_DEFAULT_MODEL = ''
const SKILLS_MODE_ALL = 'all'
const SKILLS_MODE_NONE = 'none'
const SKILLS_MODE_PICK = 'pick'

type NavKey = 'basic' | 'model' | 'skills' | 'tools' | 'knowledge' | 'mcps' | 'other'

const NAV_ITEMS: Array<{ key: NavKey; label: string }> = [
  { key: 'basic', label: '基本信息' },
  { key: 'model', label: '模型配置' },
  { key: 'skills', label: 'Skill' },
  { key: 'tools', label: '工具' },
  { key: 'knowledge', label: '知识库' },
  { key: 'mcps', label: 'MCP' },
  { key: 'other', label: '其他配置' },
]

const knowledgeEditor = useAgentKnowledgeEditor()

const message = useMessage()
const route = useRoute()
const router = useRouter()

const loading = ref(true)
const saving = ref(false)
const catalogLoading = ref(false)
const activeNav = ref<NavKey>('basic')
const agent = ref<AgentDefinitionItem | null>(null)

const chatModels = ref<LlmModel[]>([])
const providers = ref<LlmProviderItem[]>([])
const skills = ref<SkillView[]>([])
const mcpEndpoints = ref<RemoteMcpItem[]>([])
const skillFilter = ref('')
const mcpFilter = ref('')

const formAgentId = ref('')
const formName = ref('')
const formDescription = ref('')
const formEnabled = ref(true)
const formSystemPrompt = ref('')
const formModel = ref(FOLLOW_DEFAULT_MODEL)
const formSkillsMode = ref<typeof SKILLS_MODE_ALL | typeof SKILLS_MODE_NONE | typeof SKILLS_MODE_PICK>(
  SKILLS_MODE_ALL,
)
const formSkillNames = ref<string[]>([])
const formMcpNames = ref<string[]>([])
const formShell = ref(false)
const formBuiltinNames = ref<string[]>(defaultBuiltinSelection())
const formRuntime = ref(defaultRuntimeForm())
const formSandbox = ref<AgentSandboxForm>(defaultSandboxForm())
const sandboxSection = ref<{ validateBeforeSave: () => string | null } | null>(null)

const PAGE_DESC_EMPTY = '暂无描述'
const EDIT_SUBTITLE = '编辑智能体'

const apiDocsShow = ref(false)

const pageTitle = computed(() => {
  if (formName.value.trim() !== '') {
    return formName.value.trim()
  }
  if (formAgentId.value !== '') {
    return formAgentId.value
  }
  return EDIT_SUBTITLE
})

/** 页头说明：展示智能体描述 */
const pageDescription = computed(() => {
  const desc = formDescription.value.trim()
  if (desc !== '') {
    return desc
  }
  return PAGE_DESC_EMPTY
})

const providerNameById = computed(() => {
  const map = new Map<string, string>()
  for (const p of providers.value) {
    map.set(p.id, p.name)
  }
  return map
})

const modelOptions = computed<SelectOption[]>(() => {
  const options: SelectOption[] = [{ label: '跟随系统默认', value: FOLLOW_DEFAULT_MODEL }]
  for (const m of chatModels.value) {
    if (m.modelType !== 'chat' || m.enabled === false) {
      continue
    }
    let providerLabel = NONE_PROVIDER_LABEL
    const providerId = m.providerId
    if (providerId != null && providerId !== '') {
      const name = providerNameById.value.get(providerId)
      if (name != null && name !== '') {
        providerLabel = name
      } else {
        providerLabel = providerId
      }
    }
    options.push({
      label: `${providerLabel} / ${m.name}`,
      value: m.id,
    })
  }
  return options
})

const enabledSkills = computed<SkillView[]>(() => {
  const list: SkillView[] = []
  for (const s of skills.value) {
    if (s.enabled) {
      list.push(s)
    }
  }
  return list
})

const filteredSkills = computed<SkillView[]>(() => {
  const keyword = skillFilter.value.trim().toLowerCase()
  if (keyword === '') {
    return enabledSkills.value
  }
  const list: SkillView[] = []
  for (const s of enabledSkills.value) {
    const name = s.name.toLowerCase()
    const desc = (s.description ?? '').toLowerCase()
    if (name.includes(keyword) || desc.includes(keyword)) {
      list.push(s)
    }
  }
  return list
})

const filteredMcps = computed<RemoteMcpItem[]>(() => {
  const keyword = mcpFilter.value.trim().toLowerCase()
  if (keyword === '') {
    return mcpEndpoints.value
  }
  const list: RemoteMcpItem[] = []
  for (const m of mcpEndpoints.value) {
    const name = (m.name ?? '').toLowerCase()
    const id = m.id.toLowerCase()
    const desc = (m.description ?? '').toLowerCase()
    if (name.includes(keyword) || id.includes(keyword) || desc.includes(keyword)) {
      list.push(m)
    }
  }
  return list
})

const skillSelectionSummary = computed(() => {
  if (formSkillsMode.value === SKILLS_MODE_ALL) {
    return '已选择全部（含新增）'
  }
  if (formSkillsMode.value === SKILLS_MODE_NONE) {
    return '未选择任何 Skill'
  }
  return `已选择 ${formSkillNames.value.length} 项｜共 ${enabledSkills.value.length} 项`
})

function buildConfig(): AgentDefinitionConfig {
  const allSkills = formSkillsMode.value === SKILLS_MODE_ALL
  const config: AgentDefinitionConfig = {
    systemPrompt: formSystemPrompt.value,
    modelId: formModel.value,
    allSkills,
    skills: allSkills || formSkillsMode.value === SKILLS_MODE_NONE ? [] : [...formSkillNames.value],
    mcps: [...formMcpNames.value],
    builtins: [...formBuiltinNames.value],
    shell: formShell.value,
    knowledges: knowledgeEditor.buildKnowledges(),
    runtime: buildRuntimeWrite(formRuntime.value),
    sandbox: buildSandboxWrite(formSandbox.value),
  }
  return config
}

function applyConfigToForm(config: AgentDefinitionConfig | undefined): void {
  knowledgeEditor.applyKnowledges(config?.knowledges)
  formRuntime.value = normalizeRuntimeRead(config?.runtime)
  formSandbox.value = normalizeSandboxRead(config?.sandbox)
  formSystemPrompt.value = config?.systemPrompt ?? ''
  formModel.value = config?.modelId ?? FOLLOW_DEFAULT_MODEL
  formMcpNames.value = Array.isArray(config?.mcps) ? [...config.mcps] : []
  formShell.value = config?.shell === true
  if (Array.isArray(config?.builtins)) {
    formBuiltinNames.value = [...config.builtins]
  } else {
    formBuiltinNames.value = defaultBuiltinSelection()
  }
  if (config?.allSkills !== false) {
    formSkillsMode.value = SKILLS_MODE_ALL
    formSkillNames.value = []
    return
  }
  const names = Array.isArray(config.skills) ? config.skills : []
  if (names.length === 0) {
    formSkillsMode.value = SKILLS_MODE_NONE
    formSkillNames.value = []
    return
  }
  formSkillsMode.value = SKILLS_MODE_PICK
  formSkillNames.value = [...names]
}

function isBuiltinSelected(name: string): boolean {
  return formBuiltinNames.value.includes(name)
}

function toggleBuiltin(name: string): void {
  if (formBuiltinNames.value.includes(name)) {
    formBuiltinNames.value = formBuiltinNames.value.filter((n) => n !== name)
    return
  }
  formBuiltinNames.value = [...formBuiltinNames.value, name]
}

function selectDefaultBuiltins(): void {
  formBuiltinNames.value = defaultBuiltinSelection()
}

function clearBuiltins(): void {
  formBuiltinNames.value = []
}

function applyAgent(row: AgentDefinitionItem): void {
  agent.value = row
  formAgentId.value = row.agentId
  formName.value = row.name
  formDescription.value = row.description ?? ''
  formEnabled.value = row.enabled
  applyConfigToForm(row.config)
  skillFilter.value = ''
  mcpFilter.value = ''
  activeNav.value = 'basic'
}

async function ensureCatalog(): Promise<void> {
  catalogLoading.value = true
  try {
    const [models, providerList, skillRows, mcpRows] = await Promise.all([
      listModels('chat'),
      listProviders(),
      listSkills(),
      listRemoteMcp().catch(() => [] as RemoteMcpItem[]),
      knowledgeEditor.loadCatalog(),
    ])
    chatModels.value = models
    providers.value = providerList
    skills.value = skillRows
    mcpEndpoints.value = mcpRows
  } catch (err) {
    message.error(err instanceof Error ? err.message : '加载配置目录失败')
  } finally {
    catalogLoading.value = false
  }
}

async function loadAgent(): Promise<void> {
  const id = route.params.agentId
  if (typeof id !== 'string' || id.trim() === '') {
    message.error('缺少 agentId')
    void router.replace({ name: 'agents' })
    return
  }
  loading.value = true
  try {
    const row = await getAgentDefinition(id.trim())
    applyAgent(row)
    await ensureCatalog()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '加载智能体失败')
    void router.replace({ name: 'agents' })
  } finally {
    loading.value = false
  }
}

function selectNav(key: NavKey): void {
  activeNav.value = key
}

function setSkillsMode(mode: typeof SKILLS_MODE_ALL | typeof SKILLS_MODE_NONE | typeof SKILLS_MODE_PICK): void {
  formSkillsMode.value = mode
  if (mode !== SKILLS_MODE_PICK) {
    formSkillNames.value = []
  }
}

const {
  mcpCards,
  isMcpSelected,
  mcpCardDisabled,
  onMcpCard,
  mcpCardDesc,
} = useAgentMcpCards({
  formMcpNames,
  filteredMcps,
  mcpFilter,
  saving,
})

function isSkillSelected(name: string): boolean {
  if (formSkillsMode.value === SKILLS_MODE_ALL) {
    return true
  }
  if (formSkillsMode.value === SKILLS_MODE_NONE) {
    return false
  }
  return formSkillNames.value.includes(name)
}

function toggleSkill(name: string): void {
  if (formSkillsMode.value === SKILLS_MODE_ALL) {
    const next: string[] = []
    for (const s of enabledSkills.value) {
      if (s.name !== name) {
        next.push(s.name)
      }
    }
    formSkillsMode.value = next.length === 0 ? SKILLS_MODE_NONE : SKILLS_MODE_PICK
    formSkillNames.value = next
    return
  }
  if (formSkillsMode.value === SKILLS_MODE_NONE) {
    formSkillsMode.value = SKILLS_MODE_PICK
    formSkillNames.value = [name]
    return
  }
  const next: string[] = []
  let found = false
  for (const n of formSkillNames.value) {
    if (n === name) {
      found = true
      continue
    }
    next.push(n)
  }
  if (!found) {
    next.push(name)
  }
  formSkillNames.value = next
  if (next.length === 0) {
    formSkillsMode.value = SKILLS_MODE_NONE
  }
}

function selectAllSkills(): void {
  setSkillsMode(SKILLS_MODE_ALL)
}

function clearSkills(): void {
  setSkillsMode(SKILLS_MODE_NONE)
}

function goManageSkills(): void {
  void router.push({ name: 'skills' })
}

function goManageMcp(): void {
  void router.push({ name: 'mcp' })
}

function goBack(): void {
  void router.push({ name: 'agents' })
}

async function onSave(): Promise<void> {
  const name = formName.value.trim()
  if (name === '') {
    message.warning('名称不能为空')
    activeNav.value = 'basic'
    return
  }
  if (formSkillsMode.value === SKILLS_MODE_PICK && formSkillNames.value.length === 0) {
    message.warning('逐项勾选时至少选择一个 Skill，或改为「全部 / 不选」')
    activeNav.value = 'skills'
    return
  }
  if (!knowledgeEditor.validateBeforeSave()) {
    activeNav.value = 'knowledge'
    return
  }
  const sandboxError = sandboxSection.value?.validateBeforeSave() ?? null
  if (sandboxError != null) {
    message.warning(sandboxError)
    activeNav.value = 'tools'
    return
  }
  saving.value = true
  try {
    await updateAgentDefinition(formAgentId.value, {
      name,
      description: formDescription.value.trim(),
      enabled: formEnabled.value,
      config: buildConfig(),
    })
    message.success('已保存')
    goBack()
  } catch (err) {
    message.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    saving.value = false
  }
}

watch(
  () => route.params.agentId,
  () => {
    void loadAgent()
  },
)

onMounted(() => {
  void loadAgent()
})
</script>

<template>
  <DashboardPage :title="pageTitle" :description="pageDescription">
    <template #actions>
      <NButton
        :disabled="saving || loading || formAgentId === ''"
        @click="apiDocsShow = true"
      >
        API 文档
      </NButton>
      <NButton :disabled="saving || loading" @click="goBack">返回</NButton>
      <NButton type="primary" :loading="saving" :disabled="loading" @click="onSave">保存</NButton>
    </template>

    <NSpin :show="loading">
      <DashboardPanel :title="EDIT_SUBTITLE" :padded="false" class="agent-edit-panel">
        <div class="agent-edit-shell">
          <aside class="agent-edit-sidebar" aria-label="智能体配置分组">
            <button
              v-for="item in NAV_ITEMS"
              :key="item.key"
              type="button"
              class="nav-item"
              :class="{ active: activeNav === item.key }"
              @click="selectNav(item.key)"
            >
              {{ item.label }}
            </button>
          </aside>

          <div class="agent-edit-main">
          <section v-show="activeNav === 'basic'" class="agent-section">
            <NForm label-placement="top" :disabled="catalogLoading || saving">
              <div class="profile-grid">
                <NFormItem label="名称" required>
                  <NInput v-model:value="formName" placeholder="智能体名称" />
                </NFormItem>
                <NFormItem label="标识">
                  <NInput :value="formAgentId" disabled />
                </NFormItem>
              </div>
              <NFormItem label="描述">
                <NInput
                  v-model:value="formDescription"
                  type="textarea"
                  :autosize="{ minRows: 3, maxRows: 5 }"
                  placeholder="可选"
                />
              </NFormItem>
              <NFormItem label="启用">
                <NSwitch v-model:value="formEnabled" />
              </NFormItem>
            </NForm>
          </section>

          <section v-show="activeNav === 'model'" class="agent-section">
            <NForm label-placement="top" :disabled="catalogLoading || saving">
              <NFormItem label="模型">
                <NSelect
                  v-model:value="formModel"
                  :options="modelOptions"
                  filterable
                  placeholder="选择对话模型"
                />
              </NFormItem>
              <NFormItem label="系统提示词">
                <NInput
                  v-model:value="formSystemPrompt"
                  type="textarea"
                  :autosize="{ minRows: 6, maxRows: 14 }"
                  placeholder="空则使用平台默认提示词"
                />
              </NFormItem>
            </NForm>
          </section>

          <section v-show="activeNav === 'skills'" class="agent-section">
            <div class="resource-panel">
              <div class="resource-toolbar">
                <span class="resource-summary-pill">{{ skillSelectionSummary }}</span>
                <div class="resource-toolbar-right">
                  <NInput
                    v-model:value="skillFilter"
                    clearable
                    size="small"
                    placeholder="筛选 Skill…"
                    class="resource-filter"
                  />
                  <div class="resource-actions" role="group" aria-label="Skill 操作">
                    <button type="button" class="resource-act" :disabled="saving" @click="selectAllSkills">
                      全选
                    </button>
                    <button type="button" class="resource-act" :disabled="saving" @click="clearSkills">
                      清空
                    </button>
                    <span class="resource-act-sep" aria-hidden="true" />
                    <button
                      type="button"
                      class="resource-act resource-act-link"
                      :disabled="saving"
                      @click="goManageSkills"
                    >
                      去配置
                    </button>
                  </div>
                </div>
              </div>
              <div v-if="filteredSkills.length === 0" class="resource-empty">
                {{ skillFilter.trim() !== '' ? '没有匹配的 Skill' : '暂无可用 Skill' }}
              </div>
              <div v-else class="option-grid">
                <button
                  v-for="s in filteredSkills"
                  :key="s.name"
                  type="button"
                  class="option-card"
                  :class="{ selected: isSkillSelected(s.name) }"
                  :disabled="saving"
                  @click="toggleSkill(s.name)"
                >
                  <div class="option-card-title">{{ s.name }}</div>
                  <div class="option-card-desc">
                    {{ s.description != null && s.description !== '' ? s.description : '暂无描述' }}
                  </div>
                  <span class="option-card-mark" aria-hidden="true">
                    {{ isSkillSelected(s.name) ? '✓' : '+' }}
                  </span>
                </button>
              </div>
              <p v-if="formSkillsMode === SKILLS_MODE_ALL" class="section-note">
                当前为「全部」：新建启用的 Skill 会自动纳入。点选单项将切换为逐项模式。
              </p>
            </div>
          </section>

          <section v-show="activeNav === 'tools'" class="agent-section">
            <div class="resource-panel tools-panel">
              <div class="shell-block">
                <div class="shell-row">
                  <div>
                    <div class="shell-title">允许 Shell 执行</div>
                    <p class="section-note">
                      开启后，模型可以在工作区里执行命令；关闭后不可执行命令。
                    </p>
                  </div>
                  <NSwitch v-model:value="formShell" :disabled="saving" />
                </div>
              </div>
              <AgentSandboxSection
                ref="sandboxSection"
                v-model="formSandbox"
                :shell-enabled="formShell"
                :disabled="saving"
              />
              <div class="resource-toolbar">
                <span class="resource-summary-pill">已选 {{ formBuiltinNames.length }} 个内置工具</span>
                <div class="resource-toolbar-right">
                  <div class="resource-actions" role="group" aria-label="内置工具操作">
                    <button
                      type="button"
                      class="resource-act"
                      :disabled="saving"
                      @click="selectDefaultBuiltins"
                    >
                      恢复只读缺省
                    </button>
                    <button
                      type="button"
                      class="resource-act"
                      :disabled="saving"
                      @click="clearBuiltins"
                    >
                      清空
                    </button>
                  </div>
                </div>
              </div>
              <p class="section-note">勾选本 Agent 可用的内置工具。</p>
              <div class="option-grid">
                <button
                  v-for="opt in BUILTIN_TOOL_OPTIONS"
                  :key="opt.name"
                  type="button"
                  class="option-card"
                  :class="{ selected: isBuiltinSelected(opt.name), risk: opt.risk === true }"
                  :disabled="saving"
                  @click="toggleBuiltin(opt.name)"
                >
                  <div class="option-card-head">
                    <div class="option-card-title">{{ opt.label }}</div>
                    <span
                      class="option-card-tag"
                      :class="{
                        'option-card-tag-write': opt.group === 'write',
                        'option-card-tag-subagent': opt.group === 'subagent',
                      }"
                    >{{ opt.tag }}</span>
                  </div>
                  <div class="option-card-desc">{{ opt.description }}</div>
                  <span class="option-card-mark" aria-hidden="true">
                    {{ isBuiltinSelected(opt.name) ? '✓' : '+' }}
                  </span>
                </button>
              </div>
            </div>
          </section>

          <section v-show="activeNav === 'knowledge'" class="agent-section">
            <AgentKnowledgeSection :editor="knowledgeEditor" :disabled="catalogLoading || saving" />
          </section>

          <section v-show="activeNav === 'mcps'" class="agent-section">
            <div class="resource-panel">
              <div class="resource-toolbar">
                <span class="resource-summary-pill">已选 {{ formMcpNames.length }} 个</span>
                <div class="resource-toolbar-right">
                  <NInput
                    v-model:value="mcpFilter"
                    clearable
                    size="small"
                    placeholder="筛选 MCP…"
                    class="resource-filter"
                  />
                  <div class="resource-actions" role="group" aria-label="MCP 操作">
                    <button
                      type="button"
                      class="resource-act resource-act-link"
                      :disabled="saving"
                      @click="goManageMcp"
                    >
                      去配置
                    </button>
                  </div>
                </div>
              </div>
              <p class="section-note">
                选择智能体直接使用的 MCP 服务，默认不直接加载；Skill 的依赖在激活时加载。
              </p>
              <div v-if="mcpCards.length === 0" class="resource-empty">
                {{ mcpFilter.trim() !== '' ? '没有匹配的 MCP' : '暂无 MCP 端点' }}
              </div>
              <div v-else class="option-grid">
                <button
                  v-for="card in mcpCards"
                  :key="card.key"
                  type="button"
                  class="option-card"
                  :class="{ selected: isMcpSelected(card.name) }"
                  :disabled="mcpCardDisabled(card)"
                  @click="onMcpCard(card)"
                >
                  <div class="option-card-title">{{ card.name }}</div>
                  <div class="option-card-desc">{{ mcpCardDesc(card) }}</div>
                  <span class="option-card-mark" aria-hidden="true">
                    {{ isMcpSelected(card.name) ? '✓' : '+' }}
                  </span>
                </button>
              </div>
            </div>
          </section>

          <section v-show="activeNav === 'other'" class="agent-section">
            <AgentOtherConfigSection
              v-model="formRuntime"
              :disabled="catalogLoading || saving"
            />
          </section>
          </div>
        </div>
      </DashboardPanel>
    </NSpin>
    <AgentApiDocsDrawer
      v-model:show="apiDocsShow"
      :agent-id="formAgentId"
      :enabled="formEnabled"
    />
  </DashboardPage>
</template>

<style scoped>
/* 顶栏白底，侧栏浅灰，主区纯白，避免三块同色糊在一起 */
.agent-edit-panel :deep(.panel-head) {
  background: #f3f5f8;
  border-bottom: 1px solid #e8eaee;
}
.agent-edit-panel :deep(.panel-title) {
  font-size: 14px;
  font-weight: 650;
  letter-spacing: -0.01em;
}
.agent-edit-shell {
  display: flex;
  min-height: 480px;
  overflow: hidden;
  background: #fff;
}
.agent-edit-sidebar {
  width: 156px;
  flex-shrink: 0;
  padding: 12px 10px;
  background: #fff;
  border-right: 1px solid #e8eaee;
  display: flex;
  flex-direction: column;
  gap: 3px;
}
.nav-item {
  border: 0;
  border-left: 2px solid transparent;
  background: transparent;
  text-align: left;
  padding: 9px 12px;
  /* 特殊圆角豁免：侧栏折叠把手非对称圆角 */
  border-radius: 0 8px 8px 0;
  font: inherit;
  font-size: 13px;
  color: #6b7280;
  cursor: pointer;
  transition:
    background 0.12s ease,
    color 0.12s ease,
    border-color 0.12s ease;
}
.nav-item:hover {
  background: rgba(15, 23, 42, 0.04);
  color: #111827;
}
.nav-item.active {
  background: var(--vc-accent-wash-lg, rgba(37, 99, 235, 0.08));
  border-left-color: var(--vc-accent, #2563eb);
  color: var(--vc-accent, #2563eb);
  font-weight: 650;
}
.agent-edit-main {
  flex: 1;
  min-width: 0;
  padding: 22px 24px;
  background: #fff;
}
.agent-section {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.profile-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 12px;
}
@media (max-width: 720px) {
  .agent-edit-shell {
    flex-direction: column;
  }
  .agent-edit-sidebar {
    width: 100%;
    flex-direction: row;
    flex-wrap: wrap;
    border-right: 0;
    border-bottom: 1px solid #eef0f3;
  }
  .profile-grid {
    grid-template-columns: 1fr;
  }
}
.resource-panel {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.resource-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.resource-summary-pill {
  font-size: 12px;
  font-weight: 600;
  color: #6b7280;
  font-variant-numeric: tabular-nums;
}
.resource-toolbar-right {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
  margin-left: auto;
}
.resource-actions {
  display: inline-flex;
  align-items: center;
  gap: 2px;
}
.resource-act {
  border: 0;
  background: #f3f4f6;
  border-radius: var(--vc-radius-dense);
  padding: 4px 10px;
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  color: #111827;
  cursor: pointer;
}
.resource-act:hover:not(:disabled) {
  background: #e5e7eb;
  color: #030712;
}
.resource-act:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.resource-act-link {
  color: var(--vc-accent);
  background: var(--vc-accent-wash-md);
}
.resource-act-link:hover:not(:disabled) {
  background: var(--vc-accent-wash-xl);
  color: var(--vc-accent-pressed);
}
.resource-act-sep {
  width: 1px;
  height: 14px;
  margin: 0 2px;
  background: #e5e7eb;
}
.resource-filter {
  width: min(200px, 42vw);
}
.resource-empty {
  padding: 36px 12px;
  text-align: center;
  font-size: 13px;
  color: #8b909a;
  border: 1px dashed #e5e7eb;
  border-radius: var(--vc-radius-card);
  background: #fafbfc;
}
.option-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(180px, 1fr));
  gap: 10px;
}
.option-card {
  position: relative;
  display: flex;
  flex-direction: column;
  gap: 4px;
  text-align: left;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  padding: 12px 14px;
  min-height: 78px;
  font: inherit;
  cursor: pointer;
}
.option-card:hover:not(:disabled) {
  border-color: #c7d2fe;
}
.option-card.selected {
  border-color: var(--vc-accent);
  background: rgba(35, 99, 235, 0.04);
}
.option-card-readonly {
  cursor: default;
}
.option-card-head {
  display: flex;
  align-items: center;
  gap: 6px;
  padding-right: 18px;
  min-width: 0;
}
.option-card-title {
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.option-card-tag {
  flex-shrink: 0;
  font-size: 11px;
  line-height: 1;
  padding: 3px 6px;
  border-radius: var(--vc-radius-dense);
  color: #64748b;
  background: #f1f5f9;
}
.option-card-tag-write {
  color: #b45309;
  background: #fff7ed;
}
.option-card-tag-subagent {
  color: #4338ca;
  background: #eef2ff;
}
.option-card-desc {
  font-size: 12px;
  line-height: 1.45;
  color: #8b909a;
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}
.option-card-mark {
  position: absolute;
  top: 10px;
  right: 10px;
  width: 18px;
  height: 18px;
  display: inline-flex;
  align-items: center;
  justify-content: center;
  border-radius: var(--vc-radius-pill);
  font-size: 11px;
  font-weight: 700;
  color: #9ca3af;
  background: #f3f4f6;
}
.option-card.selected .option-card-mark {
  color: #fff;
  background: var(--vc-accent);
}
.section-note {
  margin: 0;
  padding: 8px 10px;
  border-radius: var(--vc-radius-control);
  background: #f8fafc;
  font-size: 12px;
  line-height: 1.6;
  color: #6b7280;
}
.tools-panel {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.shell-block {
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  padding: 12px 14px;
}
.shell-row {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}
.shell-title {
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
  margin-bottom: 6px;
}
.option-card.risk:not(.selected) {
  border-color: #f3d2c2;
}
.option-card.risk.selected {
  border-color: #d97706;
  background: rgba(217, 119, 6, 0.05);
}
.coming-desc {
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
  color: #8b909a;
}
.coming-panel {
  border: 1px dashed #d5d7db;
  border-radius: var(--vc-radius-card);
  background: #fafbfc;
  padding: 16px;
}
.coming-panel-compact {
  padding: 10px 12px;
}
.coming-title {
  font-size: 14px;
  font-weight: 650;
  color: var(--vc-text-strong);
  margin-bottom: 6px;
}
</style>
