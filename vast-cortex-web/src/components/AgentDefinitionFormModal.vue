<script setup lang="ts">
import {
  createAgentDefinition,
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
import AgentKnowledgeSection from '@/components/AgentKnowledgeSection.vue'
import AgentOtherConfigSection from '@/components/AgentOtherConfigSection.vue'
import AgentSandboxSection from '@/components/AgentSandboxSection.vue'
import { useAgentKnowledgeEditor } from '@/composables/useAgentKnowledgeEditor'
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
  NModal,
  NSelect,
  NSwitch,
  useMessage,
  type SelectOption,
} from 'naive-ui'
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'

const NONE_PROVIDER_LABEL = '未分组'

const FOLLOW_DEFAULT_MODEL = ''
const SKILLS_MODE_ALL = 'all'
const SKILLS_MODE_NONE = 'none'
const SKILLS_MODE_PICK = 'pick'
const AGENT_ID_MIN_LENGTH = 2
const AGENT_ID_MAX_LENGTH = 64
const AGENT_ID_PATTERN = /^[a-z0-9]+(?:-[a-z0-9]+)*$/
const AGENT_ID_PLACEHOLDER_DEFAULT = '留空自动生成，如 ops-assistant'
const AGENT_ID_PLACEHOLDER_HOVER = '可选 · a-z / 0-9 / -，创建后不可改'

type DialogMode = 'create' | 'edit'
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

const props = defineProps<{
  canWrite: boolean
}>()

const emit = defineEmits<{
  saved: []
}>()

const message = useMessage()
const router = useRouter()

const dialogShow = ref(false)
const dialogMode = ref<DialogMode>('create')
const saving = ref(false)
const catalogLoading = ref(false)
/** 创建态：是否展开高级配置（对齐语析 createAdvancedOpen） */
const createAdvancedOpen = ref(false)
/** 编辑态侧栏 / 创建高级区当前分段 */
const activeNav = ref<NavKey>('basic')

const chatModels = ref<LlmModel[]>([])
const providers = ref<LlmProviderItem[]>([])
const skills = ref<SkillView[]>([])
const mcpEndpoints = ref<RemoteMcpItem[]>([])
const skillFilter = ref('')
const mcpFilter = ref('')

const formAgentId = ref('')
const formAgentIdPlaceholder = ref(AGENT_ID_PLACEHOLDER_DEFAULT)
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

const isCreate = computed(() => dialogMode.value === 'create')
const showSidebar = computed(() => !isCreate.value)
const modalTitle = computed(() => (isCreate.value ? '新增智能体' : '编辑智能体'))
const locationHint = computed(() => {
  if (!isCreate.value) {
    return ''
  }
  return createAdvancedOpen.value ? '高级配置 · 可选' : '基本信息'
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

/** 从名称派生 slug；无法得到合法 id 时用 agent-{base36时间}。 */
function generateAgentId(name: string): string {
  let slug = name.trim().toLowerCase()
  slug = slug.replace(/\s+/g, '-')
  slug = slug.replace(/[^a-z0-9-]/g, '')
  slug = slug.replace(/-+/g, '-')
  slug = slug.replace(/^-+|-+$/g, '')
  if (slug.length >= AGENT_ID_MIN_LENGTH) {
    if (slug.length > AGENT_ID_MAX_LENGTH) {
      slug = slug.slice(0, AGENT_ID_MAX_LENGTH)
      slug = slug.replace(/-+$/g, '')
    }
    if (slug.length >= AGENT_ID_MIN_LENGTH && AGENT_ID_PATTERN.test(slug)) {
      return slug
    }
  }
  return `agent-${Date.now().toString(36)}`
}

function resolveCreateAgentId(raw: string, name: string): string | null {
  const trimmed = raw.trim()
  if (trimmed === '') {
    return generateAgentId(name)
  }
  if (trimmed.length < AGENT_ID_MIN_LENGTH || trimmed.length > AGENT_ID_MAX_LENGTH) {
    message.warning(`标识长度需为 ${AGENT_ID_MIN_LENGTH}-${AGENT_ID_MAX_LENGTH}`)
    return null
  }
  if (!AGENT_ID_PATTERN.test(trimmed)) {
    message.warning('标识须为小写字母、数字与连字符')
    return null
  }
  return trimmed
}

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

function resetFilters(): void {
  skillFilter.value = ''
  mcpFilter.value = ''
}

function onAgentIdPlaceholderEnter(): void {
  if (dialogMode.value === 'edit') {
    return
  }
  formAgentIdPlaceholder.value = AGENT_ID_PLACEHOLDER_HOVER
}

function onAgentIdPlaceholderLeave(): void {
  formAgentIdPlaceholder.value = AGENT_ID_PLACEHOLDER_DEFAULT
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

async function openCreate(): Promise<void> {
  if (!props.canWrite) {
    return
  }
  dialogMode.value = 'create'
  createAdvancedOpen.value = false
  activeNav.value = 'basic'
  formAgentId.value = ''
  formAgentIdPlaceholder.value = AGENT_ID_PLACEHOLDER_DEFAULT
  formName.value = ''
  formDescription.value = ''
  formEnabled.value = true
  applyConfigToForm(undefined)
  resetFilters()
  dialogShow.value = true
  await ensureCatalog()
}

async function openEdit(row: AgentDefinitionItem): Promise<void> {
  if (!props.canWrite) {
    return
  }
  dialogMode.value = 'edit'
  createAdvancedOpen.value = false
  activeNav.value = 'basic'
  formAgentId.value = row.agentId
  formAgentIdPlaceholder.value = AGENT_ID_PLACEHOLDER_DEFAULT
  formName.value = row.name
  formDescription.value = row.description ?? ''
  formEnabled.value = row.enabled
  applyConfigToForm(row.config)
  resetFilters()
  dialogShow.value = true
  await ensureCatalog()
}

function selectNav(key: NavKey): void {
  activeNav.value = key
}

function openAdvanced(): void {
  createAdvancedOpen.value = true
  if (activeNav.value === 'basic') {
    activeNav.value = 'model'
  }
}

function backToBasic(): void {
  createAdvancedOpen.value = false
  activeNav.value = 'basic'
}

function showSection(key: NavKey): boolean {
  if (isCreate.value) {
    if (!createAdvancedOpen.value) {
      return key === 'basic'
    }
    return key !== 'basic' && activeNav.value === key
  }
  return activeNav.value === key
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
    // 从「全部」点掉某一项 → 变为「其余逐项」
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
  dialogShow.value = false
}

function goManageMcp(): void {
  void router.push({ name: 'mcp' })
  dialogShow.value = false
}

async function onSave(): Promise<void> {
  if (!props.canWrite) {
    return
  }
  const name = formName.value.trim()
  if (name === '') {
    message.warning('名称不能为空')
    if (isCreate.value) {
      backToBasic()
    } else {
      activeNav.value = 'basic'
    }
    return
  }
  let createAgentId = ''
  if (dialogMode.value === 'create') {
    const resolved = resolveCreateAgentId(formAgentId.value, name)
    if (resolved == null) {
      backToBasic()
      return
    }
    createAgentId = resolved
  }
  if (formSkillsMode.value === SKILLS_MODE_PICK && formSkillNames.value.length === 0) {
    message.warning('逐项勾选时至少选择一个 Skill，或改为「全部 / 不选」')
    if (isCreate.value) {
      createAdvancedOpen.value = true
    }
    activeNav.value = 'skills'
    return
  }
  if (!knowledgeEditor.validateBeforeSave()) {
    if (isCreate.value) {
      createAdvancedOpen.value = true
    }
    activeNav.value = 'knowledge'
    return
  }
  const sandboxError = sandboxSection.value?.validateBeforeSave() ?? null
  if (sandboxError != null) {
    message.warning(sandboxError)
    if (isCreate.value) {
      createAdvancedOpen.value = true
    }
    activeNav.value = 'tools'
    return
  }
  saving.value = true
  try {
    const config = buildConfig()
    if (dialogMode.value === 'create') {
      await createAgentDefinition({
        agentId: createAgentId,
        name,
        description: formDescription.value.trim(),
        enabled: formEnabled.value,
        config,
      })
      message.success('已创建')
    } else {
      await updateAgentDefinition(formAgentId.value, {
        name,
        description: formDescription.value.trim(),
        enabled: formEnabled.value,
        config,
      })
      message.success('已保存')
    }
    dialogShow.value = false
    emit('saved')
  } catch (err) {
    message.error(err instanceof Error ? err.message : '保存失败')
  } finally {
    saving.value = false
  }
}

defineExpose({
  openCreate,
  openEdit,
})
</script>

<template>
  <NModal
    v-model:show="dialogShow"
    preset="card"
    :title="modalTitle"
    style="width: min(820px, 94vw)"
    :mask-closable="false"
    class="agent-def-modal"
  >
    <template #header-extra>
      <span v-if="isCreate" class="location-chip">{{ locationHint }}</span>
    </template>

    <div
      class="agent-modal-body"
      :class="{ 'with-sidebar': showSidebar, 'create-advanced': isCreate && createAdvancedOpen }"
    >
      <aside v-if="showSidebar" class="agent-modal-sidebar" aria-label="智能体配置分组">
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

      <div class="agent-modal-main">
        <!-- 创建：高级配置分段条 -->
        <div v-if="isCreate && createAdvancedOpen" class="adv-segment" role="tablist" aria-label="高级配置">
          <button
            v-for="item in NAV_ITEMS.slice(1)"
            :key="item.key"
            type="button"
            role="tab"
            class="adv-segment-btn"
            :class="{ active: activeNav === item.key }"
            :aria-selected="activeNav === item.key"
            @click="selectNav(item.key)"
          >
            {{ item.label }}
          </button>
        </div>

        <section v-show="showSection('basic')" class="agent-section">
          <NForm label-placement="top" :disabled="catalogLoading || saving">
            <div class="profile-grid">
              <NFormItem label="名称" required>
                <NInput v-model:value="formName" placeholder="智能体名称" />
              </NFormItem>
              <NFormItem label="标识">
                <NInput
                  v-model:value="formAgentId"
                  :disabled="dialogMode === 'edit'"
                  :placeholder="dialogMode === 'edit' ? '' : formAgentIdPlaceholder"
                  @mouseenter="onAgentIdPlaceholderEnter"
                  @mouseleave="onAgentIdPlaceholderLeave"
                />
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
          <p v-if="isCreate && !createAdvancedOpen" class="basic-hint">
            模型、Skill、工具与 MCP 可在「高级配置」中设置；也可创建后再改。
          </p>
        </section>

        <section v-show="showSection('model')" class="agent-section">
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

        <section v-show="showSection('skills')" class="agent-section">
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
                  <button
                    type="button"
                    class="resource-act"
                    :disabled="saving"
                    @click="selectAllSkills"
                  >
                    全选
                  </button>
                  <button
                    type="button"
                    class="resource-act"
                    :disabled="saving"
                    @click="clearSkills"
                  >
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

        <section v-show="showSection('tools')" class="agent-section">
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

        <section v-show="showSection('knowledge')" class="agent-section">
          <AgentKnowledgeSection :editor="knowledgeEditor" :disabled="catalogLoading || saving" />
        </section>

        <section v-show="showSection('mcps')" class="agent-section">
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

        <section v-show="showSection('other')" class="agent-section">
          <AgentOtherConfigSection
            v-model="formRuntime"
            :disabled="catalogLoading || saving"
          />
        </section>
      </div>
    </div>

    <template #footer>
      <div class="modal-footer" :class="{ 'create-footer': isCreate }">
        <template v-if="isCreate">
          <button
            v-if="createAdvancedOpen"
            type="button"
            class="create-nav-btn create-nav-back"
            :disabled="saving"
            @click="backToBasic"
          >
            <span class="create-nav-chevron" aria-hidden="true">‹</span>
            基本信息
          </button>
          <span v-else class="footer-spacer" aria-hidden="true" />
          <div class="modal-actions">
            <NButton :disabled="saving" @click="dialogShow = false">取消</NButton>
            <NButton
              v-if="!createAdvancedOpen"
              :disabled="saving || catalogLoading"
              :aria-expanded="createAdvancedOpen"
              @click="openAdvanced"
            >
              高级配置
            </NButton>
            <NButton type="primary" :loading="saving" @click="onSave">创建</NButton>
          </div>
        </template>
        <template v-else>
          <div class="modal-actions modal-actions-end">
            <NButton :disabled="saving" @click="dialogShow = false">取消</NButton>
            <NButton type="primary" :loading="saving" @click="onSave">保存</NButton>
          </div>
        </template>
      </div>
    </template>
  </NModal>
</template>

<style scoped>
.location-chip {
  display: inline-flex;
  align-items: center;
  padding: 4px 10px;
  border-radius: var(--vc-radius-pill);
  background: #f3f4f6;
  color: #4b5563;
  font-size: 12px;
}
.agent-modal-body {
  display: flex;
  gap: 0;
  min-height: 360px;
}
.agent-modal-body.with-sidebar {
  border: 1px solid #eef0f3;
  border-radius: var(--vc-radius-control);
  overflow: hidden;
}
.agent-modal-sidebar {
  width: 148px;
  flex-shrink: 0;
  padding: 10px 8px;
  background: #f8f9fb;
  border-right: 1px solid #eef0f3;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.nav-item {
  border: 0;
  background: transparent;
  text-align: left;
  padding: 9px 12px;
  border-radius: var(--vc-radius-control);
  font: inherit;
  font-size: 13px;
  color: #6b7280;
  cursor: pointer;
}
.nav-item:hover {
  background: #eef0f3;
  color: #111827;
}
.nav-item.active {
  background: #fff;
  color: var(--vc-text-strong);
  font-weight: 650;
  box-shadow: 0 1px 2px rgba(67, 72, 91, 0.06);
}
.agent-modal-main {
  flex: 1;
  min-width: 0;
  padding: 4px 4px 8px;
}
.with-sidebar .agent-modal-main {
  padding: 16px 18px;
}
.adv-segment {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 14px;
}
.adv-segment-btn {
  border: 1px solid #e5e7eb;
  background: #fff;
  border-radius: var(--vc-radius-control);
  padding: 6px 12px;
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  color: #6b7280;
  cursor: pointer;
}
.adv-segment-btn.active {
  border-color: var(--vc-accent);
  color: var(--vc-accent);
  background: rgba(35, 99, 235, 0.06);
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
  padding: 0;
}
.resource-summary-pill {
  display: inline-flex;
  align-items: center;
  max-width: 100%;
  padding: 0;
  border: 0;
  border-radius: 0;
  background: transparent;
  color: #6b7280;
  font-size: 12px;
  font-weight: 600;
  line-height: 1.4;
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
  line-height: 1.4;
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
  transition: border-color 0.12s ease, background 0.12s ease, box-shadow 0.12s ease;
}
.option-card:hover:not(:disabled) {
  border-color: #c7d2fe;
  box-shadow: 0 1px 3px rgba(67, 72, 91, 0.06);
}
.option-card.selected {
  border-color: var(--vc-accent);
  background: rgba(35, 99, 235, 0.04);
  box-shadow: inset 0 0 0 1px rgba(35, 99, 235, 0.12);
}
.option-card:disabled {
  cursor: default;
  opacity: 0.92;
}
.option-card-readonly {
  cursor: default;
}
.option-card-readonly:hover {
  border-color: #e6e8ec;
  box-shadow: none;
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
.modal-footer {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  width: 100%;
}
.modal-footer.create-footer {
  justify-content: space-between;
}
.basic-hint {
  margin: 8px 0 0;
  font-size: 12px;
  line-height: 1.6;
  color: #8b909a;
}
.footer-spacer {
  flex: 1;
}
.modal-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}
.modal-actions-end {
  margin-left: auto;
}
.create-nav-btn {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  gap: 4px;
  height: 34px;
  padding: 0 12px;
  border: 0;
  border-radius: var(--vc-radius-control);
  background: transparent;
  font: inherit;
  font-size: 13px;
  font-weight: 600;
  color: #4b5563;
  cursor: pointer;
  transition: background 0.12s ease, color 0.12s ease;
}
.create-nav-btn:hover:not(:disabled) {
  background: #f3f4f6;
  color: #111827;
}
.create-nav-btn:focus-visible {
  outline: 2px solid var(--vc-accent);
  outline-offset: 2px;
}
.create-nav-btn:disabled {
  opacity: 0.45;
  cursor: not-allowed;
}
.create-nav-chevron {
  font-size: 16px;
  font-weight: 500;
  line-height: 1;
  transform: translateY(-0.5px);
}
</style>
