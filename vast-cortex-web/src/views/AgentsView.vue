<script setup lang="ts">
import { getAgentScenario } from '@/agents/scenarios'
import {
  listEnabledAgentDefinitions,
  type AgentDefinitionItem,
} from '@/api/agentDefinitions'
import { isDockerSandboxMode } from '@/utils/agentSandboxConfig'
import {
  findMostRecentSession,
  formatSessionTime,
  getSessionMessages,
  groupSessionMetas,
  loadSessionMetas,
  removeSessionMessages,
  saveSessionMetas,
  setSessionMessages,
  type AgentMessage,
  type AgentPendingToolConfirm,
  type AgentSessionMeta,
  type AgentToolStep,
} from '@/agents/sessionStore'
import { formatAgentStreamError } from '@/agents/agentStreamError'
import { buildToolStepView } from '@/agents/toolStepDisplay'
import {
  formatToolConfirmArgs,
  getToolConfirmQuestion,
  getToolConfirmSummary,
} from '@/agents/toolConfirmDisplay'
import { highlightReady, renderAssistantMarkdown } from '@/agents/renderMarkdown'
import {
  AgentHttpError,
  postAgentSessionStream,
  type AgentSessionResumeItem,
} from '@/api/agent'
import {
  deleteAgentSession,
  getAgentSessionMessages,
  listAgentSessions,
  patchAgentSession,
  toAgentMessage,
  toSessionMeta,
} from '@/api/agentSessions'
import { listModels } from '@/api/models'
import { listProviders, type LlmProviderItem } from '@/api/providers'
import { ApiError, apiErrorMessage } from '@/api/http'
import UserAccountMenu from '@/components/UserAccountMenu.vue'
import AgentDefinitionFormModal from '@/components/AgentDefinitionFormModal.vue'
import SessionAgentPicker from '@/components/SessionAgentPicker.vue'
import SessionModelPicker from '@/components/SessionModelPicker.vue'
import { useSystemModels } from '@/composables/useSystemModels'
import { useAssistantStreamReveal } from '@/composables/useAssistantStreamReveal'
import {
  AGENT_SCROLL_FOLLOW_THRESHOLD_PX,
  AGENT_SESSION_MESSAGE_MAX_CHARS,
  AGENT_THINKING_DISPLAY_BACKLOG_THRESHOLD,
  AGENT_THINKING_DISPLAY_CHARS_PER_FRAME,
  AGENT_THINKING_DISPLAY_DRAIN_CHARS_PER_FRAME,
  AGENT_THINKING_DISPLAY_FRAME_MS,
  AGENT_THINKING_DISPLAY_MIN_CHARS,
} from '@/constants'
import vastMark from '@/assets/vast-mark.svg'
import { uuid } from '@/utils/uuid'
import { useAuthStore } from '@/stores/auth'
import type { LlmModel } from '@/types/admin'
import { NAlert, NButton, NDropdown, NInput, NModal, NTooltip, useDialog, useMessage } from 'naive-ui'
import type { DropdownOption } from 'naive-ui'
import { computed, nextTick, onMounted, onUnmounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'

/** 部分浏览器 IME 选词时 keydown 的 keyCode（配合 isComposing） */
const IME_KEY_CODE = 229
const DEFAULT_HOME_PLACEHOLDER = '随便问一句，或先选择智能体…'
const DEFAULT_AGENT_PLACEHOLDER = '输入问题，开始与当前 Agent 对话…'
const DEFAULT_SESSION_PLACEHOLDER = '继续对话…'
const SESSION_TITLE_MAX_CHARS = 28
const SESSION_PREVIEW_MAX_CHARS = 36
const SESSION_TITLE_RENAME_MAX_CHARS = 64
const HISTORY_EMPTY_HINT = '历史消息未保存在本地，请继续提问'
const THINKING_LIVE_LABEL = '思考中…'
const PINNED_LIMIT_HINT = '置顶数量已达上限，请先取消部分置顶'
/** 单流约束：有会话在后台生成时禁止另开请求 */
const STREAMING_BUSY_HINT = '请等待当前生成完成，或先点击「停止」'
const TOOL_CONFIRM_PENDING_HINT = '请先确认或拒绝待执行的工具调用'
/** resume 轮次无用户可见文案（不写 user 行）；气泡侧用占位避免空发送拦截 */
const TOOL_CONFIRM_RESUME_PLACEHOLDER = '（工具确认续跑）'
const MODEL_CATALOG_EMPTY_HINT = '目录暂无可用对话模型，请先去「模型管理」配置'
const FOLLOW_DEFAULT_LABEL = '跟随系统对话模型'
/** 侧栏会话列表：停止滑动后隐藏滚动条的延迟 */
const SESSION_SCROLLBAR_HIDE_MS = 800
const AGENT_PICKER_BOUND_SESSION_HINT = '当前会话已绑定编排 Agent，请新建会话后再切换'
const AGENT_PICKER_EXISTING_SESSION_HINT = '已有会话不能中途绑定编排 Agent，请新建会话'

const router = useRouter()
const route = useRoute()
const message = useMessage()
const dialog = useDialog()
const auth = useAuthStore()
const { refresh, defaultPresent, settled, aliasModelId } = useSystemModels()

const sessions = ref<AgentSessionMeta[]>([])
const activeSessionId = ref('')
const messages = ref<AgentMessage[]>([])
const draft = ref('')
const streaming = ref(false)
/** 正在跑 SSE 的会话；可与 activeSessionId 不同（切走后台继续） */
const streamingSessionId = ref('')
const historyEnabled = ref(true)
const sessionsLoading = ref(false)
const messagesLoading = ref(false)
const messagesLoadError = ref(false)
const renameOpen = ref(false)
const renameDraft = ref('')
const renameSessionId = ref('')
const renameSubmitting = ref(false)
const expandedTools = ref<Record<string, boolean>>({})
const expandedToolSteps = ref<Record<string, boolean>>({})
const expandedThinking = ref<Record<string, boolean>>({})
const listRef = ref<HTMLElement | null>(null)
const showEmptyHome = ref(true)
const showLlmUnavailableBanner = ref(false)
const selectedScenarioId = ref<string | undefined>(undefined)
/** 编排 Agent；与场景互斥，选中后隐藏模型选择器 */
const selectedAgentId = ref<string | undefined>(undefined)
const orchestratedAgents = ref<AgentDefinitionItem[]>([])
const agentsLoading = ref(false)
const agentFormModalRef = ref<InstanceType<typeof AgentDefinitionFormModal> | null>(null)
const streamingAssistantId = ref('')
const sessionMenuOpenId = ref('')
const followStream = ref(true)
const showJumpToBottom = ref(false)
/** 思考区内部滚动是否贴底跟随（与外层 messages 跟滚独立） */
const followThinking = ref(true)
/** 各消息 thinking-body DOM，用于流式增长时滚到底 */
const thinkingBodyEls = new Map<string, HTMLElement>()
/** 当前流开始时刻与每秒跳动的时钟（驱动「思考中 · Ns」标签） */
const streamStartedAt = ref(0)
const nowTick = ref(0)
let thinkingClockTimer: ReturnType<typeof setInterval> | null = null

/** 会话级模型选择：null=未初始化；''=跟随系统 default；非空=目录模型 id */
const selectedModelId = ref<string | null>(null)
const chatModels = ref<LlmModel[]>([])
const providers = ref<LlmProviderItem[]>([])
const modelsLoading = ref(false)

watch(
  streaming,
  (active) => {
    if (active) {
      if (thinkingClockTimer == null) {
        nowTick.value = Date.now()
        thinkingClockTimer = setInterval(() => {
          nowTick.value = Date.now()
        }, 1000)
      }
      return
    }
    if (thinkingClockTimer != null) {
      clearInterval(thinkingClockTimer)
      thinkingClockTimer = null
    }
  },
  { immediate: true },
)

const sessionListScrolling = ref(false)
let sessionScrollHideTimer: ReturnType<typeof setTimeout> | null = null

function onSessionGroupsScroll(): void {
  sessionListScrolling.value = true
  if (sessionScrollHideTimer != null) {
    clearTimeout(sessionScrollHideTimer)
  }
  sessionScrollHideTimer = setTimeout(() => {
    sessionListScrolling.value = false
    sessionScrollHideTimer = null
  }, SESSION_SCROLLBAR_HIDE_MS)
}

onUnmounted(() => {
  if (thinkingClockTimer != null) {
    clearInterval(thinkingClockTimer)
    thinkingClockTimer = null
  }
  if (sessionScrollHideTimer != null) {
    clearTimeout(sessionScrollHideTimer)
    sessionScrollHideTimer = null
  }
})

const activeScenario = computed(() => getAgentScenario(selectedScenarioId.value))

const showAgentBanner = computed(() => settled.value && !defaultPresent())

const composerPlaceholder = computed(() => {
  const scenario = activeScenario.value
  if (scenario != null) {
    return scenario.placeholder
  }
  if (hasAgentId(selectedAgentId.value)) {
    return DEFAULT_AGENT_PLACEHOLDER
  }
  if (showEmptyHome.value) {
    return DEFAULT_HOME_PLACEHOLDER
  }
  return DEFAULT_SESSION_PLACEHOLDER
})

const groupedSessions = computed(() => groupSessionMetas(sessions.value))

const eligibleChatModels = computed(() => {
  const result: LlmModel[] = []
  for (const m of chatModels.value) {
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

const providerNameById = computed(() => {
  const map = new Map<string, string>()
  for (const p of providers.value) {
    map.set(p.id, p.name)
  }
  return map
})

const hasEligibleChatModels = computed(() => eligibleChatModels.value.length > 0)

function hasAgentId(id: string | undefined | null): id is string {
  return id != null && id !== ''
}

/** 当前活跃会话已落库的编排 Agent（有值则不可改绑 / 解绑） */
function boundAgentIdOf(sessionId: string): string | undefined {
  for (const s of sessions.value) {
    if (s.id === sessionId && hasAgentId(s.agentId)) {
      return s.agentId
    }
  }
  return undefined
}

const agentBound = computed(() => {
  if (hasAgentId(selectedAgentId.value)) {
    return true
  }
  if (activeSessionId.value === '' || showEmptyHome.value) {
    return false
  }
  return boundAgentIdOf(activeSessionId.value) != null
})

/** 非空白首页的已有会话：编排 Agent 选择器只读 */
const agentPickerReadOnly = computed(() => {
  return !showEmptyHome.value && activeSessionId.value !== ''
})

const canManageAgents = computed(() => auth.isAdminOrAbove)

const agentPickerDisabled = computed(() => {
  if (agentPickerReadOnly.value) {
    return true
  }
  return streaming.value
})

/** 流式生成中、无可用模型、或已绑编排 Agent 时禁用选择器 */
const modelSelectorDisabled = computed(() => {
  if (agentBound.value) {
    return true
  }
  if (!hasEligibleChatModels.value) {
    return true
  }
  return streaming.value
})

const modelSelectorHint = computed(() => {
  if (agentBound.value) {
    return '已选用编排 Agent，模型由定义锁定'
  }
  if (!hasEligibleChatModels.value) {
    return MODEL_CATALOG_EMPTY_HINT
  }
  return ''
})

const selectedAgentDockerSandbox = computed(() => {
  const id = selectedAgentId.value
  if (!hasAgentId(id)) {
    return false
  }
  for (const a of orchestratedAgents.value) {
    if (a.agentId === id) {
      return isDockerSandboxMode(a.sandboxMode ?? a.config?.sandbox?.mode)
    }
  }
  return false
})

const selectedAgentGuide = computed(() => {
  const id = selectedAgentId.value
  if (!hasAgentId(id)) {
    return ''
  }
  for (const a of orchestratedAgents.value) {
    if (a.agentId !== id) {
      continue
    }
    const desc = a.description
    if (desc != null && desc.trim() !== '') {
      return desc.trim()
    }
    return a.name
  }
  return id
})

const activeTitle = computed(() => {
  for (const s of sessions.value) {
    if (s.id === activeSessionId.value) {
      return s.title
    }
  }
  return '新建会话'
})

const historyEmpty = computed(() => {
  if (historyEnabled.value) {
    return false
  }
  if (showEmptyHome.value || streaming.value || messagesLoading.value) {
    return false
  }
  return messages.value.length === 0
})

/** 当前视图是否就是正在生成的那条会话 */
const viewingStreamingSession = computed(() => {
  if (!streaming.value || showEmptyHome.value) {
    return false
  }
  return activeSessionId.value !== '' && activeSessionId.value === streamingSessionId.value
})

let msgSeq = 0
let streamAbort: AbortController | null = null
let thinkingPending = ''
let thinkingPendingAssistantId = ''
let thinkingDrainTimerId: ReturnType<typeof setTimeout> | null = null

/** 切走前把当前视图消息写入缓存，避免丢本地增量 */
function persistViewMessages(): void {
  const sid = activeSessionId.value
  if (sid === '' || showEmptyHome.value) {
    return
  }
  setSessionMessages(sid, messages.value)
}

/**
 * 改写指定会话的消息列表：后台流只动缓存；正在看该会话时同步 messages。
 */
function mutateSessionMessages(
  sessionId: string,
  mutator: (list: AgentMessage[]) => AgentMessage[],
): void {
  if (sessionId === '') {
    return
  }
  const viewing =
    !showEmptyHome.value && activeSessionId.value === sessionId
  const base = viewing ? messages.value : getSessionMessages(sessionId)
  const next = mutator(base)
  setSessionMessages(sessionId, next)
  if (viewing) {
    messages.value = next
  }
}

function messagesOfSession(sessionId: string): AgentMessage[] {
  if (!showEmptyHome.value && activeSessionId.value === sessionId) {
    return messages.value
  }
  return getSessionMessages(sessionId)
}

function focusStreamingSession(): void {
  const sid = streamingSessionId.value
  if (sid === '') {
    return
  }
  loadSession(sid)
}

function clearStreamingState(): void {
  streaming.value = false
  streamAbort = null
  streamingAssistantId.value = ''
  streamingSessionId.value = ''
}

function resetThinkingBuffer(): void {
  thinkingPending = ''
  thinkingPendingAssistantId = ''
  if (thinkingDrainTimerId != null) {
    clearTimeout(thinkingDrainTimerId)
    thinkingDrainTimerId = null
  }
}

function resolveThinkingDrainTake(): number {
  if (thinkingPending.length > AGENT_THINKING_DISPLAY_BACKLOG_THRESHOLD) {
    return AGENT_THINKING_DISPLAY_DRAIN_CHARS_PER_FRAME
  }
  return AGENT_THINKING_DISPLAY_CHARS_PER_FRAME
}

function thinkingDrainTick(): void {
  thinkingDrainTimerId = null
  if (thinkingPending === '' || thinkingPendingAssistantId === '') {
    return
  }
  let take = resolveThinkingDrainTake()
  if (take > thinkingPending.length) {
    take = thinkingPending.length
  }
  const slice = thinkingPending.slice(0, take)
  thinkingPending = thinkingPending.slice(take)
  appendThinkingContent(thinkingPendingAssistantId, slice)
  if (viewingStreamingSession.value) {
    void scrollToBottom()
    void scrollThinkingBodyToBottom(thinkingPendingAssistantId)
  }
  if (thinkingPending.length > 0) {
    thinkingDrainTimerId = setTimeout(thinkingDrainTick, AGENT_THINKING_DISPLAY_FRAME_MS)
    return
  }
  // 后台排空耗尽：补一次持久化（collapse 后仍在 drain 时，finish 已先 persist 过半截思考）
  persistStreamingMessages()
}

function scheduleThinkingDrain(): void {
  if (thinkingDrainTimerId != null) {
    return
  }
  thinkingDrainTimerId = setTimeout(thinkingDrainTick, AGENT_THINKING_DISPLAY_FRAME_MS)
}

function flushThinkingPendingImmediate(assistantId: string): void {
  if (assistantId === '' || thinkingPendingAssistantId !== assistantId) {
    return
  }
  if (thinkingDrainTimerId != null) {
    clearTimeout(thinkingDrainTimerId)
    thinkingDrainTimerId = null
  }
  if (thinkingPending !== '') {
    appendThinkingContent(assistantId, thinkingPending)
    thinkingPending = ''
  }
}

function enqueueThinkingDelta(assistantId: string, delta: string): void {
  if (assistantId !== thinkingPendingAssistantId) {
    flushThinkingPendingImmediate(thinkingPendingAssistantId)
    thinkingPendingAssistantId = assistantId
  }
  thinkingPending += delta
  scheduleThinkingDrain()
}

function nextId(prefix: string): string {
  msgSeq += 1
  return `${prefix}-${Date.now()}-${msgSeq}`
}

function abortStream(): void {
  if (streamAbort != null) {
    streamAbort.abort()
    streamAbort = null
  }
}

function stopStream(): void {
  const assistantId = streamingAssistantId.value
  const sid = streamingSessionId.value
  try {
    if (assistantId !== '') {
      markThinkingEnded(assistantId)
      streamReveal.flushImmediate(assistantId)
      flushThinkingPendingImmediate(assistantId)
      // 须在 clearStreamingState 之前：AbortError 回来时 streamingAssistantId 已空，补不上
      markAssistantInterrupted(assistantId, 'aborted', '已停止')
    }
    resetThinkingBuffer()
    streamReveal.reset()
    abortStream()
  } finally {
    // 无论 flush/abort 是否抛错，都必须解开 streaming，否则无法再发消息
    clearStreamingState()
  }
  showJumpToBottom.value = false
  if (sid !== '') {
    if (!showEmptyHome.value && activeSessionId.value === sid) {
      setSessionMessages(sid, messages.value)
    }
  }
}

/** 主动停止 / 连接中止：未完成工具步骤依赖 failed 显示「已中断」 */
function markAssistantInterrupted(
  assistantId: string,
  errorCode: string,
  errorMessage: string,
): void {
  if (assistantId === '') {
    return
  }
  updateAssistantMessage(assistantId, (m) => ({
    ...m,
    failed: true,
    errorCode,
    errorMessage,
  }))
}

function finishStreamReveal(assistantId: string): void {
  const sid = streamingSessionId.value
  showJumpToBottom.value = false
  let preview = ''
  const list = sid !== '' ? messagesOfSession(sid) : messages.value
  for (const m of list) {
    if (m.id === assistantId) {
      preview = m.content
      break
    }
  }
  // 失败/无正文时用最近用户消息，避免把侧栏 preview 清空成「暂无预览」
  if (preview.trim() === '') {
    for (let i = list.length - 1; i >= 0; i--) {
      const m = list[i]
      if (m.role === 'user' && m.content.trim() !== '') {
        preview = m.content
        break
      }
    }
  }
  if (preview.trim() !== '' && sid !== '') {
    finalizeSessionPreview(preview, sid)
  }
  if (sid !== '') {
    if (!showEmptyHome.value && activeSessionId.value === sid) {
      setSessionMessages(sid, messages.value)
    }
  }
  clearStreamingState()
  streamReveal.reset()
}

function persistSessions(): void {
  if (!historyEnabled.value) {
    saveSessionMetas(sessions.value)
  }
}

function syncScenarioFromSession(sessionId: string): void {
  for (const s of sessions.value) {
    if (s.id === sessionId) {
      if (s.scenarioId != null && s.scenarioId !== '') {
        selectedScenarioId.value = s.scenarioId
      } else {
        selectedScenarioId.value = undefined
      }
      if (hasAgentId(s.agentId)) {
        selectedAgentId.value = s.agentId
      } else {
        selectedAgentId.value = undefined
      }
      return
    }
  }
  selectedScenarioId.value = undefined
  selectedAgentId.value = undefined
}

function persistScenarioToActiveSession(scenarioId: string | undefined): void {
  const sid = activeSessionId.value
  if (sid === '' || showEmptyHome.value) {
    return
  }
  const updated: AgentSessionMeta[] = []
  for (const s of sessions.value) {
    if (s.id === sid) {
      updated.push({ ...s, scenarioId })
    } else {
      updated.push(s)
    }
  }
  sessions.value = updated
  persistSessions()
}

function warnAgentPickerReadOnly(): void {
  const bound = boundAgentIdOf(activeSessionId.value)
  if (bound != null) {
    message.warning(AGENT_PICKER_BOUND_SESSION_HINT)
    return
  }
  message.warning(AGENT_PICKER_EXISTING_SESSION_HINT)
}

function onSelectAgent(agentId: string | undefined): void {
  if (agentPickerReadOnly.value) {
    warnAgentPickerReadOnly()
    return
  }
  selectedAgentId.value = agentId
  if (hasAgentId(agentId)) {
    selectedScenarioId.value = undefined
    persistScenarioToActiveSession(undefined)
  }
}

function goAgentManage(): void {
  void router.push({ name: 'agents' })
}

function goEditAgent(agentId: string): void {
  void router.push({ name: 'agent-definition-edit', params: { agentId } })
}

function openCreateAgent(): void {
  if (!canManageAgents.value) {
    void router.push({ name: 'agents' })
    return
  }
  void agentFormModalRef.value?.openCreate()
}

function onAgentDefinitionSaved(): void {
  void reloadOrchestratedAgents()
}

function sessionStatus(sessionId: string): 'running' | 'idle' | 'done' {
  if (streaming.value && streamingSessionId.value === sessionId) {
    return 'running'
  }
  for (const s of sessions.value) {
    if (s.id === sessionId) {
      if (s.preview !== '') {
        return 'done'
      }
      return 'idle'
    }
  }
  return 'idle'
}

function loadSession(sessionId: string): void {
  persistViewMessages()
  showEmptyHome.value = false
  activeSessionId.value = sessionId
  syncScenarioFromSession(sessionId)
  syncModelSelectionFromSession(sessionId)
  messagesLoadError.value = false
  messagesLoading.value = false
  const cached = getSessionMessages(sessionId)
  // 后台仍在生成：只用内存缓存，避免拉历史冲掉未完成增量；保留展开态
  if (streaming.value && streamingSessionId.value === sessionId) {
    messages.value = cached
    followStream.value = true
    showJumpToBottom.value = false
    void scrollToBottom(true)
    return
  }
  if (cached.length > 0 || !historyEnabled.value) {
    messages.value = cached
    applyMessageUiState(messages.value)
    followStream.value = true
    showJumpToBottom.value = false
    void scrollToBottom(true)
    return
  }
  messages.value = []
  messagesLoading.value = true
  void fetchSessionMessages(sessionId)
}

async function fetchSessionMessages(sessionId: string): Promise<void> {
  try {
    const res = await getAgentSessionMessages(sessionId)
    if (activeSessionId.value !== sessionId) {
      return
    }
    const loaded: AgentMessage[] = []
    for (const item of res.items) {
      loaded.push(toAgentMessage(item))
    }
    setSessionMessages(sessionId, loaded)
    messages.value = loaded
    applyMessageUiState(loaded)
    messagesLoadError.value = false
    followStream.value = true
    showJumpToBottom.value = false
    void scrollToBottom(true)
  } catch (err) {
    if (activeSessionId.value !== sessionId) {
      return
    }
    messagesLoadError.value = true
    message.error(apiErrorMessage(err, '加载历史消息失败'))
  } finally {
    if (activeSessionId.value === sessionId) {
      messagesLoading.value = false
    }
  }
}

function applyMessageUiState(list: AgentMessage[]): void {
  expandedTools.value = {}
  expandedToolSteps.value = {}
  expandedThinking.value = {}
  const confirmIndex: Record<string, number> = {}
  const confirmDecisions: Record<string, Record<number, boolean>> = {}
  const confirmArgsExpanded: Record<string, boolean> = {}
  for (const m of list) {
    if (m.thinking != null && m.thinking !== '') {
      expandedThinking.value[m.id] = false
    }
    if (m.toolSteps != null && m.toolSteps.length > 0) {
      expandedTools.value[m.id] = true
    }
    if (
      m.awaitingToolConfirm === true
      && m.pendingToolConfirms != null
      && m.pendingToolConfirms.length > 0
    ) {
      expandedTools.value[m.id] = true
      confirmIndex[m.id] = 0
      confirmDecisions[m.id] = {}
      confirmArgsExpanded[m.id] = false
    }
  }
  toolConfirmIndexByMsg.value = confirmIndex
  toolConfirmDecisionsByMsg.value = confirmDecisions
  toolConfirmArgsExpandedByMsg.value = confirmArgsExpanded
}

function onNewAgent(): void {
  persistViewMessages()
  showEmptyHome.value = true
  activeSessionId.value = ''
  messages.value = []
  messagesLoading.value = false
  messagesLoadError.value = false
  draft.value = ''
  selectedScenarioId.value = undefined
  selectedAgentId.value = undefined
  selectedModelId.value = defaultActiveChatModelId()
}

async function toggleSessionPinned(sessionId: string): Promise<void> {
  if (!historyEnabled.value) {
    return
  }
  let previous: AgentSessionMeta | null = null
  let nextPinned = false
  const updated: AgentSessionMeta[] = []
  for (const s of sessions.value) {
    if (s.id === sessionId) {
      previous = s
      nextPinned = s.pinned !== true
      if (nextPinned) {
        updated.push({ ...s, pinned: true })
      } else {
        updated.push({ ...s, pinned: undefined })
      }
    } else {
      updated.push(s)
    }
  }
  sessions.value = updated
  try {
    await patchAgentSession(sessionId, { pinned: nextPinned })
  } catch (err) {
    if (previous != null) {
      const rolled: AgentSessionMeta[] = []
      for (const s of sessions.value) {
        if (s.id === sessionId) {
          rolled.push(previous)
        } else {
          rolled.push(s)
        }
      }
      sessions.value = rolled
    }
    if (err instanceof ApiError && err.status === 400) {
      message.warning(err.message !== '' ? err.message : PINNED_LIMIT_HINT)
      return
    }
    message.error(apiErrorMessage(err, '更新置顶失败'))
  }
}

async function deleteSession(sessionId: string): Promise<void> {
  if (streaming.value && streamingSessionId.value === sessionId) {
    stopStream()
  }
  const wasActive = activeSessionId.value === sessionId
  const previous = sessions.value
  const previousMessages = getSessionMessages(sessionId)
  removeSessionMessages(sessionId)
  const remaining: AgentSessionMeta[] = []
  for (const s of sessions.value) {
    if (s.id !== sessionId) {
      remaining.push(s)
    }
  }
  sessions.value = remaining
  if (historyEnabled.value) {
    try {
      await deleteAgentSession(sessionId)
    } catch (err) {
      sessions.value = previous
      setSessionMessages(sessionId, previousMessages)
      message.error(apiErrorMessage(err, '删除会话失败'))
      return
    }
  }
  persistSessions()
  if (!wasActive) {
    return
  }
  const next = findMostRecentSession(remaining)
  if (next != null) {
    loadSession(next.id)
    return
  }
  onNewAgent()
}

function confirmDeleteSession(session: AgentSessionMeta): void {
  dialog.warning({
    title: '删除会话',
    content: `确定删除「${session.title}」？会话消息将一并清除。`,
    positiveText: '删除',
    negativeText: '取消',
    onPositiveClick: () => {
      deleteSession(session.id)
    },
  })
}

function sessionMenuOptions(session: AgentSessionMeta): DropdownOption[] {
  const options: DropdownOption[] = []
  if (historyEnabled.value) {
    let pinLabel = '置顶'
    if (session.pinned === true) {
      pinLabel = '取消置顶'
    }
    options.push({ label: pinLabel, key: 'pin' })
    options.push({ label: '重命名', key: 'rename' })
  }
  options.push({
    label: '删除',
    key: 'delete',
    props: {
      style: 'color: #c0392b',
    },
  })
  return options
}

function onSessionMenuSelect(key: string | number, session: AgentSessionMeta): void {
  if (key === 'pin') {
    void toggleSessionPinned(session.id)
    return
  }
  if (key === 'rename') {
    openRenameSession(session)
    return
  }
  if (key === 'delete') {
    confirmDeleteSession(session)
  }
}

function openRenameSession(session: AgentSessionMeta): void {
  renameSessionId.value = session.id
  renameDraft.value = session.title
  renameSubmitting.value = false
  renameOpen.value = true
}

function closeRenameSession(): void {
  renameOpen.value = false
  renameSessionId.value = ''
  renameDraft.value = ''
  renameSubmitting.value = false
}

async function submitRenameSession(): Promise<void> {
  const sessionId = renameSessionId.value
  const title = renameDraft.value.trim()
  if (sessionId === '') {
    return
  }
  if (title === '') {
    message.warning('标题不能为空')
    return
  }
  if (title.length > SESSION_TITLE_RENAME_MAX_CHARS) {
    message.warning(`标题最多 ${SESSION_TITLE_RENAME_MAX_CHARS} 字符`)
    return
  }
  renameSubmitting.value = true
  try {
    await renameSession(sessionId, title)
    closeRenameSession()
  } finally {
    renameSubmitting.value = false
  }
}

async function renameSession(sessionId: string, title: string): Promise<void> {
  let previousTitle = ''
  const updated: AgentSessionMeta[] = []
  for (const s of sessions.value) {
    if (s.id === sessionId) {
      previousTitle = s.title
      updated.push({ ...s, title })
    } else {
      updated.push(s)
    }
  }
  sessions.value = updated
  try {
    await patchAgentSession(sessionId, { title })
  } catch (err) {
    const rolled: AgentSessionMeta[] = []
    for (const s of sessions.value) {
      if (s.id === sessionId) {
        rolled.push({ ...s, title: previousTitle })
      } else {
        rolled.push(s)
      }
    }
    sessions.value = rolled
    message.error(apiErrorMessage(err, '重命名失败'))
  }
}

function onSessionMenuShowChange(show: boolean, sessionId: string): void {
  if (show) {
    sessionMenuOpenId.value = sessionId
    return
  }
  if (sessionMenuOpenId.value === sessionId) {
    sessionMenuOpenId.value = ''
  }
}

async function scrollToBottom(force = false): Promise<void> {
  if (!force && !followStream.value) {
    return
  }
  await nextTick()
  const el = listRef.value
  if (el != null) {
    el.scrollTop = el.scrollHeight
  }
}

function setThinkingBodyEl(messageId: string, el: unknown): void {
  if (el instanceof HTMLElement) {
    thinkingBodyEls.set(messageId, el)
    return
  }
  thinkingBodyEls.delete(messageId)
}

/** 思考正文在 max-height 内独立滚动，需与外层 messages 分开贴底 */
async function scrollThinkingBodyToBottom(assistantId: string, force = false): Promise<void> {
  if (!force && !followThinking.value) {
    return
  }
  await nextTick()
  const el = thinkingBodyEls.get(assistantId)
  if (el == null) {
    return
  }
  el.scrollTop = el.scrollHeight
}

/** 用户滚动时更新跟随状态：贴底恢复跟随，离底停止跟随并露出「回到底部」 */
function onMessagesScroll(): void {
  const el = listRef.value
  if (el == null) {
    return
  }
  const distance = el.scrollHeight - el.scrollTop - el.clientHeight
  const nearBottom = distance <= AGENT_SCROLL_FOLLOW_THRESHOLD_PX
  followStream.value = nearBottom
  showJumpToBottom.value = !nearBottom
}

/** 仅跟踪当前流式消息的思考区内滚动，贴底则恢复跟随 */
function onThinkingBodyScroll(messageId: string): void {
  if (messageId !== streamingAssistantId.value) {
    return
  }
  const el = thinkingBodyEls.get(messageId)
  if (el == null) {
    return
  }
  const distance = el.scrollHeight - el.scrollTop - el.clientHeight
  followThinking.value = distance <= AGENT_SCROLL_FOLLOW_THRESHOLD_PX
}

function jumpToBottom(): void {
  followStream.value = true
  showJumpToBottom.value = false
  void scrollToBottom(true)
}

onMounted(() => {
  showEmptyHome.value = true
  activeSessionId.value = ''
  selectedScenarioId.value = undefined
  selectedAgentId.value = undefined
  // 深链：自建卡入口带 agent；仅消费入站 query，不回写 URL
  const agentFromQuery = route.query.agent
  if (typeof agentFromQuery === 'string' && agentFromQuery.trim() !== '') {
    selectedAgentId.value = agentFromQuery.trim()
  }
  sessionsLoading.value = true
  void reloadOrchestratedAgents()
  void (async () => {
    try {
      const res = await listAgentSessions()
      historyEnabled.value = res.historyEnabled
      if (res.historyEnabled) {
        const next: AgentSessionMeta[] = []
        for (const item of res.items) {
          next.push(toSessionMeta(item))
        }
        sessions.value = next
      } else {
        sessions.value = loadSessionMetas()
      }
    } catch (err) {
      historyEnabled.value = true
      sessions.value = []
      message.error(apiErrorMessage(err, '加载会话列表失败'))
    } finally {
      sessionsLoading.value = false
    }
  })()
  void refresh()
  void loadChatModelCatalog()
})

async function loadChatModelCatalog(): Promise<void> {
  modelsLoading.value = true
  try {
    const [models, providerList] = await Promise.all([listModels('chat'), listProviders(), refresh()])
    chatModels.value = models
    providers.value = providerList
    if (selectedModelId.value == null) {
      selectedModelId.value = defaultActiveChatModelId()
    }
  } catch (err) {
    chatModels.value = []
    providers.value = []
    message.error(apiErrorMessage(err, '加载模型目录失败'))
  } finally {
    modelsLoading.value = false
  }
}

function defaultActiveChatModelId(): string | null {
  const id = aliasModelId('default')
  if (id === '') {
    return null
  }
  for (const m of eligibleChatModels.value) {
    if (m.id === id) {
      return id
    }
  }
  return null
}

function sessionAgentName(agentId: string): string {
  for (const a of orchestratedAgents.value) {
    if (a.agentId === agentId) {
      return a.name
    }
  }
  return agentId
}

/** 侧栏副行：自建智能体显示名称；否则显示模型 */
function sessionModelLabel(session: AgentSessionMeta): string {
  const agentId = session.agentId
  if (hasAgentId(agentId)) {
    return sessionAgentName(agentId)
  }
  if (session.modelId == null || session.modelId === '') {
    return FOLLOW_DEFAULT_LABEL
  }
  let modelName = session.modelName
  if (modelName == null || modelName === '') {
    modelName = session.modelId
  }
  if (session.providerName != null && session.providerName !== '') {
    return `${session.providerName} · ${modelName}`
  }
  return modelName
}

function goModels(): void {
  void router.push('/models')
}

function syncModelSelectionFromSession(sessionId: string): void {
  for (const s of sessions.value) {
    if (s.id !== sessionId) {
      continue
    }
    if (s.modelId != null && s.modelId !== '') {
      selectedModelId.value = s.modelId
      return
    }
    // 会话未绑目录模型：跟随系统 default，不上送 modelId
    selectedModelId.value = ''
    return
  }
  selectedModelId.value = defaultActiveChatModelId()
}

function modelIdForRequest(): string | undefined {
  const id = selectedModelId.value
  if (id == null || id === '') {
    return undefined
  }
  return id
}

function isToolsExpanded(messageId: string): boolean {
  return expandedTools.value[messageId] !== false
}

function toggleTools(messageId: string): void {
  const cur = isToolsExpanded(messageId)
  expandedTools.value = { ...expandedTools.value, [messageId]: !cur }
}

function toolStepKey(messageId: string, stepIndex: number): string {
  return `${messageId}:${stepIndex}`
}

function hasToolStepDetails(item: { view: ReturnType<typeof buildToolStepView> }): boolean {
  return item.view.fields.length > 0 || item.view.body !== ''
}

function isToolStepExpanded(messageId: string, stepIndex: number): boolean {
  return expandedToolSteps.value[toolStepKey(messageId, stepIndex)] === true
}

function toggleToolStep(messageId: string, stepIndex: number): void {
  const key = toolStepKey(messageId, stepIndex)
  const cur = expandedToolSteps.value[key] === true
  expandedToolSteps.value = { ...expandedToolSteps.value, [key]: !cur }
}

function toggleThinking(messageId: string): void {
  const cur = expandedThinking.value[messageId] === true
  const next = !cur
  expandedThinking.value = { ...expandedThinking.value, [messageId]: next }
  if (next && messageId === streamingAssistantId.value) {
    followThinking.value = true
    void scrollThinkingBodyToBottom(messageId, true)
  }
}

function hasThinking(m: AgentMessage): boolean {
  return m.thinking != null && m.thinking !== ''
}

function ensureThinkingExpanded(assistantId: string): void {
  if (expandedThinking.value[assistantId] !== true) {
    expandedThinking.value = { ...expandedThinking.value, [assistantId]: true }
  }
}

function showThinkingBlock(m: AgentMessage): boolean {
  if (hasThinking(m)) {
    return true
  }
  // 历史恢复：仅有 thinkingMs、无正文 → 展示不可展开标签
  if (m.thinkingMs != null && m.thinkingMs >= 0 && !hasThinking(m)) {
    return true
  }
  if (streaming.value && m.id === streamingAssistantId.value && m.content === '') {
    return expandedThinking.value[m.id] === true
  }
  return false
}

function thinkingExpandable(m: AgentMessage): boolean {
  return hasThinking(m)
}

function isThinkingLive(m: AgentMessage): boolean {
  if (m.content !== '') {
    return false
  }
  if (expandedThinking.value[m.id] !== true) {
    return false
  }
  if (streaming.value && m.id === streamingAssistantId.value) {
    return true
  }
  return false
}

/** 流式中思考文字未积攒到阈值时隐藏孤字（静默期显示动画占位）；历史/已结束消息直接显示 */
function showThinkingBodyText(m: AgentMessage): boolean {
  if (!hasThinking(m)) {
    return false
  }
  if (streaming.value && m.id === streamingAssistantId.value && m.content === '') {
    return (m.thinking?.length ?? 0) >= AGENT_THINKING_DISPLAY_MIN_CHARS
  }
  return true
}

function showThinkingDots(m: AgentMessage): boolean {
  if (expandedThinking.value[m.id] !== true) {
    return false
  }
  if (showThinkingBodyText(m)) {
    return false
  }
  if (isThinkingLive(m)) {
    return true
  }
  if (streaming.value && m.id === streamingAssistantId.value && m.content === '') {
    return true
  }
  return false
}

function showAssistantBody(m: AgentMessage): boolean {
  if (m.content !== '') {
    return true
  }
  if (showThinkingBlock(m)) {
    return false
  }
  return streamReveal.isDraining(m.id)
}

function showStreamCursor(m: AgentMessage): boolean {
  if (m.role !== 'assistant') {
    return false
  }
  if (m.content === '' && showThinkingBlock(m)) {
    return false
  }
  if (streaming.value && m.id === streamingAssistantId.value) {
    return true
  }
  return streamReveal.isDraining(m.id)
}

function appendThinkingContent(assistantId: string, delta: string): void {
  updateAssistantMessage(assistantId, (m) => ({
    ...m,
    thinking: (m.thinking ?? '') + delta,
  }))
}

function updateAssistantMessage(assistantId: string, mutate: (m: AgentMessage) => AgentMessage): void {
  const sid = streamingSessionId.value
  if (sid === '') {
    const next: AgentMessage[] = []
    for (const m of messages.value) {
      next.push(m.id === assistantId ? mutate(m) : m)
    }
    messages.value = next
    return
  }
  mutateSessionMessages(sid, (list) => {
    const next: AgentMessage[] = []
    for (const m of list) {
      next.push(m.id === assistantId ? mutate(m) : m)
    }
    return next
  })
}

/** 首个 thinking_delta 记 t0 */
function markThinkingStarted(assistantId: string): void {
  updateAssistantMessage(assistantId, (m) =>
    m.thinkingStartedAt != null ? m : { ...m, thinkingStartedAt: Date.now() },
  )
}

/** 首个非 thinking 事件记 t1（幂等） */
function markThinkingEnded(assistantId: string): void {
  updateAssistantMessage(assistantId, (m) =>
    m.thinkingStartedAt == null || m.thinkingEndedAt != null
      ? m
      : { ...m, thinkingEndedAt: Date.now() },
  )
}

/** 思考区块标签：思考中 · Ns / 已深度思考 · Ns / 深度思考 */
function thinkingLabel(m: AgentMessage): string {
  if (isThinkingLive(m)) {
    const started = streamStartedAt.value
    if (started > 0 && nowTick.value >= started) {
      const seconds = Math.floor((nowTick.value - started) / 1000)
      return `思考中 · ${seconds}s`
    }
    return THINKING_LIVE_LABEL
  }
  if (m.thinkingMs != null && m.thinkingMs >= 0) {
    const seconds = Math.max(1, Math.ceil(m.thinkingMs / 1000))
    return `已深度思考 · ${seconds}s`
  }
  if (m.thinkingStartedAt != null && m.thinkingEndedAt != null && hasThinking(m)) {
    const seconds = Math.max(1, Math.ceil((m.thinkingEndedAt - m.thinkingStartedAt) / 1000))
    return `已深度思考 · ${seconds}s`
  }
  return '深度思考'
}

function collapseThinking(assistantId: string): void {
  markThinkingEnded(assistantId)
  if (expandedThinking.value[assistantId] === true) {
    expandedThinking.value = { ...expandedThinking.value, [assistantId]: false }
  }
  // 不 flush：收起后继续按帧排空（展开可见持续增长，最终完整）；仅用户主动停止时立即定格
}

function ensureSessionForSend(titleSource: string): string {
  if (activeSessionId.value !== '' && !showEmptyHome.value) {
    return activeSessionId.value
  }
  const id = uuid()
  let title = titleSource.trim()
  if (title.length > SESSION_TITLE_MAX_CHARS) {
    title = `${title.slice(0, SESSION_TITLE_MAX_CHARS)}…`
  }
  if (title === '') {
    title = '新会话'
  }
  let preview = titleSource.trim()
  if (preview.length > SESSION_PREVIEW_MAX_CHARS) {
    preview = `${preview.slice(0, SESSION_PREVIEW_MAX_CHARS)}…`
  }
  const now = Date.now()
  const created: AgentSessionMeta = {
    id,
    title,
    preview,
    updatedAt: now,
    scenarioId: selectedScenarioId.value,
  }
  applySelectedModelToMeta(created)
  sessions.value = [created, ...sessions.value]
  activeSessionId.value = id
  showEmptyHome.value = false
  messages.value = []
  persistSessions()
  return id
}

/** 按当前选择器状态写入会话侧栏展示用的模型字段（含跟随 default 时清空）。 */
function applySelectedModelToMeta(meta: AgentSessionMeta): void {
  const modelId = selectedModelId.value
  if (modelId == null || modelId === '') {
    delete meta.modelId
    delete meta.modelName
    delete meta.providerName
    return
  }
  meta.modelId = modelId
  delete meta.modelName
  delete meta.providerName
  for (const m of eligibleChatModels.value) {
    if (m.id !== modelId) {
      continue
    }
    if (m.name != null && m.name !== '') {
      meta.modelName = m.name
    }
    const pid = m.providerId
    if (pid != null && pid !== '') {
      const pname = providerNameById.value.get(pid)
      if (pname != null && pname !== '') {
        meta.providerName = pname
      }
    }
    break
  }
}

/** 换模后立刻刷新侧栏「供应商 · 模型」文案，不必等整表重载。 */
function syncActiveSessionModelMeta(sessionId: string): void {
  if (sessionId === '') {
    return
  }
  const updated: AgentSessionMeta[] = []
  let changed = false
  for (const s of sessions.value) {
    if (s.id !== sessionId) {
      updated.push(s)
      continue
    }
    const next: AgentSessionMeta = { ...s }
    applySelectedModelToMeta(next)
    const prevId = s.modelId == null ? '' : s.modelId
    const nextId = next.modelId == null ? '' : next.modelId
    if (
      prevId !== nextId
      || s.modelName !== next.modelName
      || s.providerName !== next.providerName
    ) {
      changed = true
    }
    updated.push(next)
  }
  if (!changed) {
    return
  }
  sessions.value = updated
  persistSessions()
}


function appendAssistantContent(assistantId: string, delta: string): void {
  const sid = streamingSessionId.value
  if (sid === '') {
    return
  }
  mutateSessionMessages(sid, (list) => {
    const next: AgentMessage[] = []
    for (const m of list) {
      if (m.id === assistantId) {
        next.push({ ...m, content: m.content + delta })
      } else {
        next.push(m)
      }
    }
    return next
  })
}

const streamReveal = useAssistantStreamReveal(appendAssistantContent, () => {
  if (viewingStreamingSession.value) {
    void scrollToBottom()
  }
})

function appendToolStart(assistantId: string, toolName: string, toolCallId?: string): void {
  const sid = streamingSessionId.value
  if (sid === '') {
    return
  }
  mutateSessionMessages(sid, (list) => {
    const next: AgentMessage[] = []
    for (const m of list) {
      if (m.id !== assistantId) {
        next.push(m)
        continue
      }
      const steps: AgentToolStep[] = m.toolSteps != null ? [...m.toolSteps] : []
      if (toolCallId != null && toolCallId !== '') {
        for (const existing of steps) {
          if (existing.toolCallId === toolCallId) {
            next.push(m)
            return next
          }
        }
      }
      const step: AgentToolStep = { name: toolName, detail: '', completed: false }
      if (toolCallId != null && toolCallId !== '') {
        step.toolCallId = toolCallId
      }
      steps.push(step)
      next.push({ ...m, toolSteps: steps })
    }
    return next
  })
  expandedTools.value = { ...expandedTools.value, [assistantId]: true }
}

function finalizeSessionPreview(previewSource: string, sessionId?: string): void {
  let sid = sessionId
  if (sid == null || sid === '') {
    sid = activeSessionId.value
  }
  if (sid === '') {
    return
  }
  let preview = previewSource.trim()
  if (preview.length > SESSION_PREVIEW_MAX_CHARS) {
    preview = `${preview.slice(0, SESSION_PREVIEW_MAX_CHARS)}…`
  }
  const now = Date.now()
  const updated: AgentSessionMeta[] = []
  for (const s of sessions.value) {
    if (s.id === sid) {
      updated.push({ ...s, preview, updatedAt: now, scenarioId: selectedScenarioId.value })
    } else {
      updated.push(s)
    }
  }
  sessions.value = updated
  persistSessions()
}

function persistStreamingMessages(): void {
  const sid = streamingSessionId.value
  if (sid === '') {
    persistViewMessages()
    return
  }
  if (!showEmptyHome.value && activeSessionId.value === sid) {
    setSessionMessages(sid, messages.value)
  }
}

function handleAgentHttpError(err: unknown, assistantId: string): void {
  if (err instanceof AgentHttpError) {
    if (err.status === 401) {
      auth.clearToken()
      void router.push({ name: 'login', query: { redirect: '/agents/chat' } })
      return
    }
    if (err.status === 503 && err.code === 'llm_unavailable') {
      showLlmUnavailableBanner.value = true
    }
    const text = formatAgentStreamError(err.code, err.message)
    if (assistantId !== '') {
      updateAssistantMessage(assistantId, (m) => ({
        ...m,
        failed: true,
        errorCode: err.code,
        errorMessage: err.message,
      }))
    }
    message.error(text)
    return
  }
  if (assistantId !== '') {
    updateAssistantMessage(assistantId, (m) => ({
      ...m,
      failed: true,
      errorMessage: '发送失败，请稍后重试',
    }))
  }
  message.error('发送失败，请稍后重试')
}

function handleStreamEvent(assistantId: string, eventName: string, data: Record<string, unknown>): void {
  const event = eventName.trim()
  if (event === 'REASONING_MESSAGE_CONTENT' || event === 'REASONING_MESSAGE_CHUNK') {
    ensureThinkingExpanded(assistantId)
    markThinkingStarted(assistantId)
    const delta = data.delta
    if (typeof delta === 'string' && delta !== '') {
      enqueueThinkingDelta(assistantId, delta)
    }
    return
  }
  if (event === 'TEXT_MESSAGE_CONTENT' || event === 'TEXT_MESSAGE_CHUNK') {
    collapseThinking(assistantId)
    const delta = data.delta
    if (typeof delta === 'string' && delta !== '') {
      streamReveal.enqueue(assistantId, delta)
    }
    return
  }
  if (event === 'TOOL_CALL_START') {
    collapseThinking(assistantId)
    const name = data.toolCallName
    if (typeof name === 'string' && name !== '') {
      const callId = typeof data.toolCallId === 'string' ? data.toolCallId : undefined
      appendToolStart(assistantId, name, callId)
      if (viewingStreamingSession.value) {
        void scrollToBottom()
      }
    }
    return
  }
  if (event === 'TOOL_CALL_RESULT') {
    // AG-UI：END 只表示入参流结束；真正结果在 RESULT.content
    const detail = typeof data.content === 'string' ? data.content : ''
    const callId = typeof data.toolCallId === 'string' ? data.toolCallId : ''
    applyToolResult(assistantId, callId, detail)
    if (viewingStreamingSession.value) {
      void scrollToBottom()
    }
    return
  }
  if (event === 'TOOL_CALL_END') {
    // 忽略：模型发完工具入参就会 END，此时工具尚未执行，提前 completed 会丢掉 RESULT 正文
    return
  }
  if (event === 'RUN_FINISHED') {
    collapseThinking(assistantId)
    const confirms = parseInterruptsFromRunFinished(data)
    if (confirms.length > 0) {
      applyRequireUserConfirm(assistantId, confirms)
      if (viewingStreamingSession.value) {
        void scrollToBottom()
      }
    }
    streamReveal.markStreamEnded(assistantId, finishStreamReveal)
    return
  }
  if (event === 'RUN_ERROR') {
    collapseThinking(assistantId)
    let errCode = ''
    if (typeof data.code === 'string' && data.code !== '') {
      errCode = data.code
    }
    let errMsg = ''
    if (typeof data.message === 'string' && data.message !== '') {
      errMsg = data.message
    }
    if (errCode === 'llm_unavailable') {
      showLlmUnavailableBanner.value = true
    }
    const displayError = formatAgentStreamError(errCode, errMsg)
    updateAssistantMessage(assistantId, (m) => ({
      ...m,
      failed: true,
      errorCode: errCode !== '' ? errCode : undefined,
      errorMessage: errMsg !== '' ? errMsg : undefined,
    }))
    streamReveal.markStreamEnded(assistantId, (id) => {
      finishStreamReveal(id)
      message.error(displayError)
    })
  }
}

/** 按 toolCallId 写入工具结果；无 id 时回退到最近未完成步骤 */
function applyToolResult(assistantId: string, toolCallId: string, output: string): void {
  const sid = streamingSessionId.value
  if (sid === '') {
    return
  }
  mutateSessionMessages(sid, (list) => {
    const next: AgentMessage[] = []
    for (const m of list) {
      if (m.id !== assistantId) {
        next.push(m)
        continue
      }
      const steps: AgentToolStep[] = m.toolSteps != null ? [...m.toolSteps] : []
      let target = -1
      if (toolCallId !== '') {
        for (let i = 0; i < steps.length; i++) {
          if (steps[i].toolCallId === toolCallId) {
            target = i
            break
          }
        }
      }
      if (target < 0) {
        for (let i = steps.length - 1; i >= 0; i--) {
          if (!steps[i].completed) {
            target = i
            break
          }
        }
      }
      if (target >= 0) {
        const prev = steps[target]
        const detail = output !== '' ? output : prev.detail
        steps[target] = { ...prev, detail, completed: true }
      }
      next.push({ ...m, toolSteps: steps })
    }
    return next
  })
}

async function onSend(): Promise<void> {
  if (streaming.value) {
    message.warning(STREAMING_BUSY_HINT)
    return
  }
  const text = draft.value.trim()
  if (text === '') {
    return
  }
  draft.value = ''
  await sendText(text, {})
}

interface SendTextOptions {
  /** 显式指定场景；省略则用当前 chip 选中项 */
  scenarioId?: string
  /** HITL 续跑：AG-UI resume[] */
  resume?: AgentSessionResumeItem[]
  /** resume 时不追加 user 气泡 */
  skipUserBubble?: boolean
  /** resume 续写原确认气泡（业界：协议两轮、UI 一条） */
  resumeAssistantId?: string
}

function hasAwaitingToolConfirm(): boolean {
  for (const m of messages.value) {
    if (m.role === 'assistant' && m.awaitingToolConfirm === true) {
      return true
    }
  }
  return false
}

/** 从 RUN_FINISHED.outcome.interrupts[] 解析待确认工具 */
function parseInterruptsFromRunFinished(data: Record<string, unknown>): AgentPendingToolConfirm[] {
  const outcome = data.outcome
  if (outcome == null || typeof outcome !== 'object' || Array.isArray(outcome)) {
    return []
  }
  const outcomeObj = outcome as Record<string, unknown>
  const outcomeType = outcomeObj.type
  if (outcomeType !== 'interrupt') {
    return []
  }
  const raw = outcomeObj.interrupts
  if (!Array.isArray(raw)) {
    return []
  }
  const rows: AgentPendingToolConfirm[] = []
  for (const item of raw) {
    if (item == null || typeof item !== 'object') {
      continue
    }
    const row = item as Record<string, unknown>
    const interruptId = typeof row.id === 'string' ? row.id : ''
    const toolCallId = typeof row.toolCallId === 'string' ? row.toolCallId : ''
    if (interruptId === '') {
      continue
    }
    let name = ''
    let input: Record<string, unknown> = {}
    const metadata = row.metadata
    if (metadata != null && typeof metadata === 'object' && !Array.isArray(metadata)) {
      const meta = metadata as Record<string, unknown>
      if (typeof meta.toolName === 'string') {
        name = meta.toolName
      }
      if (meta.toolInput != null && typeof meta.toolInput === 'object' && !Array.isArray(meta.toolInput)) {
        input = meta.toolInput as Record<string, unknown>
      }
    }
    if (name === '') {
      name = toolCallId !== '' ? toolCallId : interruptId
    }
    rows.push({
      id: toolCallId !== '' ? toolCallId : interruptId,
      interruptId,
      name,
      input,
    })
  }
  return rows
}

/** 多工具确认：当前下标 / 逐项决策 / 参数是否展开（按 assistant 消息 id） */
const toolConfirmIndexByMsg = ref<Record<string, number>>({})
const toolConfirmDecisionsByMsg = ref<Record<string, Record<number, boolean>>>({})
const toolConfirmArgsExpandedByMsg = ref<Record<string, boolean>>({})

function applyRequireUserConfirm(assistantId: string, confirms: AgentPendingToolConfirm[]): void {
  if (confirms.length === 0) {
    return
  }
  toolConfirmIndexByMsg.value = { ...toolConfirmIndexByMsg.value, [assistantId]: 0 }
  toolConfirmDecisionsByMsg.value = { ...toolConfirmDecisionsByMsg.value, [assistantId]: {} }
  toolConfirmArgsExpandedByMsg.value = {
    ...toolConfirmArgsExpandedByMsg.value,
    [assistantId]: false,
  }
  updateAssistantMessage(assistantId, (m) => {
    // 把 interrupt.toolCallId 写回未完成步骤，resume 的 RESULT 才能对上并带出执行结果
    const steps = m.toolSteps != null ? [...m.toolSteps] : []
    let confirmIdx = 0
    for (let i = 0; i < steps.length && confirmIdx < confirms.length; i++) {
      const step = steps[i]
      if (step.completed) {
        continue
      }
      const confirm = confirms[confirmIdx]
      confirmIdx += 1
      if (confirm.id !== '' && (step.toolCallId == null || step.toolCallId === '')) {
        steps[i] = { ...step, toolCallId: confirm.id }
      }
    }
    return {
      ...m,
      toolSteps: steps.length > 0 ? steps : m.toolSteps,
      pendingToolConfirms: confirms,
      awaitingToolConfirm: true,
    }
  })
  expandedTools.value = { ...expandedTools.value, [assistantId]: true }
}

function confirmToolDisplayName(name: string): string {
  return buildToolStepView({ name, detail: '', completed: false }).displayName
}

/** 仅下划线转空格不算独立文案，避免「execute sql / execute_sql」重复展示 */
function confirmToolPrimaryLabel(name: string): string {
  const display = confirmToolDisplayName(name)
  if (display === name.replace(/_/g, ' ')) {
    return name
  }
  return display
}

function confirmToolShowRawName(name: string): boolean {
  return confirmToolPrimaryLabel(name) !== name
}

function activeToolConfirm(
  msgId: string,
  pending: AgentPendingToolConfirm[],
): AgentPendingToolConfirm | null {
  if (pending.length === 0) {
    return null
  }
  const index = toolConfirmIndexByMsg.value[msgId] ?? 0
  const safe = Math.min(Math.max(index, 0), pending.length - 1)
  return pending[safe] ?? null
}

function toolConfirmProgressLabel(msgId: string, total: number): string {
  if (total <= 1) {
    return ''
  }
  const index = toolConfirmIndexByMsg.value[msgId] ?? 0
  return `${Math.min(index + 1, total)} / ${total}`
}

function isToolConfirmArgsExpanded(msgId: string): boolean {
  return toolConfirmArgsExpandedByMsg.value[msgId] === true
}

function toggleToolConfirmArgs(msgId: string): void {
  toolConfirmArgsExpandedByMsg.value = {
    ...toolConfirmArgsExpandedByMsg.value,
    [msgId]: !isToolConfirmArgsExpanded(msgId),
  }
}

function clearToolConfirmUi(msgId: string): void {
  const nextIndex = { ...toolConfirmIndexByMsg.value }
  delete nextIndex[msgId]
  toolConfirmIndexByMsg.value = nextIndex
  const nextDecisions = { ...toolConfirmDecisionsByMsg.value }
  delete nextDecisions[msgId]
  toolConfirmDecisionsByMsg.value = nextDecisions
  const nextExpanded = { ...toolConfirmArgsExpandedByMsg.value }
  delete nextExpanded[msgId]
  toolConfirmArgsExpandedByMsg.value = nextExpanded
}

async function submitToolConfirmDecisions(
  assistantId: string,
  pending: AgentPendingToolConfirm[],
  decisions: Record<number, boolean>,
): Promise<void> {
  const resume: AgentSessionResumeItem[] = []
  for (let i = 0; i < pending.length; i++) {
    const item = pending[i]
    const approved = decisions[i] === true
    resume.push({
      interruptId: item.interruptId,
      status: 'resolved',
      payload: { approved },
    })
  }
  clearToolConfirmUi(assistantId)
  updateAssistantMessage(assistantId, (m) => ({
    ...m,
    awaitingToolConfirm: false,
    pendingToolConfirms: undefined,
  }))
  await sendText(TOOL_CONFIRM_RESUME_PLACEHOLDER, {
    resume,
    skipUserBubble: true,
    resumeAssistantId: assistantId,
  })
}

/** 逐项允许/拒绝；最后一项时汇总提交（对齐 Yuxi 多工具审批） */
async function decideActiveToolConfirm(assistantId: string, confirmed: boolean): Promise<void> {
  if (streaming.value) {
    message.warning(STREAMING_BUSY_HINT)
    return
  }
  let pending: AgentPendingToolConfirm[] = []
  for (const m of messages.value) {
    if (m.id === assistantId && m.pendingToolConfirms != null) {
      pending = m.pendingToolConfirms
      break
    }
  }
  if (pending.length === 0) {
    return
  }
  const index = toolConfirmIndexByMsg.value[assistantId] ?? 0
  const safeIndex = Math.min(Math.max(index, 0), pending.length - 1)
  const nextDecisions = {
    ...(toolConfirmDecisionsByMsg.value[assistantId] ?? {}),
    [safeIndex]: confirmed,
  }
  toolConfirmDecisionsByMsg.value = {
    ...toolConfirmDecisionsByMsg.value,
    [assistantId]: nextDecisions,
  }
  if (safeIndex < pending.length - 1) {
    toolConfirmIndexByMsg.value = {
      ...toolConfirmIndexByMsg.value,
      [assistantId]: safeIndex + 1,
    }
    toolConfirmArgsExpandedByMsg.value = {
      ...toolConfirmArgsExpandedByMsg.value,
      [assistantId]: false,
    }
    return
  }
  await submitToolConfirmDecisions(assistantId, pending, nextDecisions)
}

/** 发送一条用户消息（发送 / 重新生成 / 重试共用路径：追加 user + assistant 气泡） */
async function sendText(text: string, options: SendTextOptions): Promise<void> {
  if (text === '') {
    return
  }
  if (streaming.value) {
    message.warning(STREAMING_BUSY_HINT)
    return
  }
  const isConfirmResume = options.resume != null && options.resume.length > 0
  if (!isConfirmResume && hasAwaitingToolConfirm()) {
    message.warning(TOOL_CONFIRM_PENDING_HINT)
    return
  }
  if (!isConfirmResume && text.length > AGENT_SESSION_MESSAGE_MAX_CHARS) {
    message.warning(`消息过长，最多 ${AGENT_SESSION_MESSAGE_MAX_CHARS} 字符`)
    return
  }

  let scenarioId = selectedScenarioId.value
  if ('scenarioId' in options) {
    scenarioId = options.scenarioId
  }
  const sessionId = ensureSessionForSend(isConfirmResume ? '工具确认' : text)
  const alreadyBound = boundAgentIdOf(sessionId)
  const pickAgent = alreadyBound == null && hasAgentId(selectedAgentId.value)
  const useAgentPath = alreadyBound != null || pickAgent
  const requestAgentId = pickAgent ? selectedAgentId.value : undefined

  if (pickAgent && hasAgentId(requestAgentId)) {
    // 首轮绑定后本地也记上，后续轮次隐藏模型选择器
    const updated: AgentSessionMeta[] = []
    for (const s of sessions.value) {
      if (s.id === sessionId) {
        updated.push({ ...s, agentId: requestAgentId, scenarioId: undefined })
      } else {
        updated.push(s)
      }
    }
    sessions.value = updated
    persistSessions()
  } else if (!useAgentPath) {
    syncActiveSessionModelMeta(sessionId)
  }
  if (alreadyBound != null) {
    selectedAgentId.value = alreadyBound
  }

  if (!isConfirmResume && options.skipUserBubble !== true) {
    // 发送即刷新侧栏预览（失败/仅 thinking 时也有文案）；成功流结束后再被 assistant 正文覆盖
    finalizeSessionPreview(text, sessionId)

    const userMsg: AgentMessage = {
      id: nextId('u'),
      role: 'user',
      content: text,
      scenarioId: useAgentPath ? undefined : scenarioId,
    }
    messages.value = [...messages.value, userMsg]
  }

  let assistantId = ''
  const resumeAssistantId = options.resumeAssistantId
  if (
    isConfirmResume
    && resumeAssistantId != null
    && resumeAssistantId !== ''
  ) {
    assistantId = resumeAssistantId
    setSessionMessages(sessionId, messages.value)
  } else {
    assistantId = nextId('a')
    const assistantMsg: AgentMessage = {
      id: assistantId,
      role: 'assistant',
      content: '',
      toolSteps: [],
    }
    messages.value = [...messages.value, assistantMsg]
    setSessionMessages(sessionId, messages.value)
  }
  expandedTools.value = { ...expandedTools.value, [assistantId]: true }
  expandedThinking.value = { ...expandedThinking.value, [assistantId]: true }

  abortStream()
  resetThinkingBuffer()
  streamReveal.reset()
  const controller = new AbortController()
  streamAbort = controller
  streaming.value = true
  streamingSessionId.value = sessionId
  streamingAssistantId.value = assistantId
  streamStartedAt.value = Date.now()
  followStream.value = true
  followThinking.value = true
  showJumpToBottom.value = false
  void scrollToBottom(true)

  try {
    await postAgentSessionStream({
      message: isConfirmResume ? '' : text,
      runId: uuid(),
      scenarioId: useAgentPath ? undefined : scenarioId,
      agentId: requestAgentId,
      modelId: useAgentPath ? undefined : modelIdForRequest(),
      resume: options.resume,
      sessionId,
      signal: controller.signal,
      onEvent: (evt) => {
        handleStreamEvent(assistantId, evt.event, evt.data)
      },
    })
    if (streaming.value && streamingAssistantId.value !== '') {
      streamReveal.markStreamEnded(streamingAssistantId.value, finishStreamReveal)
    }
  } catch (err) {
    if (err instanceof DOMException && err.name === 'AbortError') {
      const id = streamingAssistantId.value
      const sid = streamingSessionId.value
      if (id !== '') {
        streamReveal.flushImmediate(id)
        flushThinkingPendingImmediate(id)
        // stopStream 已标过 interrupted；其它 abort 路径在此补上
        markAssistantInterrupted(id, 'aborted', '已停止')
      }
      resetThinkingBuffer()
      streamReveal.reset()
      if (sid !== '' && !showEmptyHome.value && activeSessionId.value === sid) {
        setSessionMessages(sid, messages.value)
      }
      clearStreamingState()
      return
    }
    const id = streamingAssistantId.value
    const sid = streamingSessionId.value
    if (id !== '') {
      streamReveal.flushImmediate(id)
      flushThinkingPendingImmediate(id)
    }
    resetThinkingBuffer()
    streamReveal.reset()
    handleAgentHttpError(err, id)
    if (sid !== '' && !showEmptyHome.value && activeSessionId.value === sid) {
      setSessionMessages(sid, messages.value)
    }
    clearStreamingState()
  }
}

/** Enter 发送；IME 选词（isComposing / keyCode 229）不发送，Shift+Enter 换行 */
function onComposerKeydown(event: KeyboardEvent): void {
  if (event.key !== 'Enter' || event.shiftKey) {
    return
  }
  if (event.isComposing || event.keyCode === IME_KEY_CODE) {
    return
  }
  event.preventDefault()
  void onSend()
}

function goAdmin(): void {
  void router.push({ name: 'overview' })
}

async function reloadOrchestratedAgents(): Promise<void> {
  agentsLoading.value = true
  try {
    orchestratedAgents.value = await listEnabledAgentDefinitions()
  } catch {
    orchestratedAgents.value = []
  } finally {
    agentsLoading.value = false
  }
}

function toolStepStillRunning(m: AgentMessage, step: AgentToolStep): boolean {
  // resume 结果写在新气泡；旧条未完成 ≠ 仍在执行
  return !step.completed
    && m.failed !== true
    && m.awaitingToolConfirm !== true
    && streaming.value
    && m.id === streamingAssistantId.value
}

function toolStepStatusLabel(m: AgentMessage, step: AgentToolStep): string {
  if (step.completed) {
    return '已完成'
  }
  if (m.awaitingToolConfirm === true) {
    return '待确认'
  }
  if (m.failed === true) {
    return '已中断'
  }
  if (streaming.value && m.id === streamingAssistantId.value) {
    return '运行中'
  }
  return '已确认'
}

function toolStepStatusClass(m: AgentMessage, step: AgentToolStep): string {
  if (step.completed) {
    return 'tool-step-status-done'
  }
  if (m.awaitingToolConfirm === true) {
    return 'tool-step-status-confirm'
  }
  if (m.failed === true) {
    return 'tool-step-status-stopped'
  }
  if (streaming.value && m.id === streamingAssistantId.value) {
    return 'tool-step-status-running'
  }
  return 'tool-step-status-done'
}

function toolStepsWithView(steps: AgentToolStep[]): Array<{ step: AgentToolStep; view: ReturnType<typeof buildToolStepView> }> {
  const rows: Array<{ step: AgentToolStep; view: ReturnType<typeof buildToolStepView> }> = []
  for (const step of steps) {
    rows.push({ step, view: buildToolStepView(step) })
  }
  return rows
}

function agentStreamErrorText(m: AgentMessage): string {
  return formatAgentStreamError(m.errorCode, m.errorMessage)
}

function assistantFailedLabel(m: AgentMessage): string {
  if (m.errorCode === 'aborted') {
    return '已停止'
  }
  return '⚠ 生成失败'
}

async function copyMessageContent(m: AgentMessage): Promise<void> {
  if (m.content === '') {
    return
  }
  try {
    await navigator.clipboard.writeText(m.content)
    message.success('已复制')
  } catch {
    message.error('复制失败，请手动选择复制')
  }
}

/** v-html 内代码块复制按钮：事件代理（渲染结果不受 Vue 事件绑定管理） */
function onMessagesClick(e: MouseEvent): void {
  const target = e.target as HTMLElement | null
  if (target == null) {
    return
  }
  const btn = target.closest<HTMLButtonElement>('.md-code-copy')
  if (btn == null) {
    return
  }
  const codeWrap = btn.closest('.md-code')
  let code = ''
  if (codeWrap != null) {
    const codeEl = codeWrap.querySelector('pre code')
    if (codeEl != null) {
      code = codeEl.textContent ?? ''
    }
  }
  if (code === '') {
    return
  }
  void navigator.clipboard.writeText(code).then(
    () => message.success('代码已复制'),
    () => message.error('复制失败'),
  )
}

interface MarkdownCacheEntry {
  content: string
  highlighted: boolean
  html: string
}

/** 助手正文 Markdown HTML；按消息对象缓存（流式 tick 会换新对象，自然 miss） */
const markdownCache = new WeakMap<AgentMessage, MarkdownCacheEntry>()

function assistantHtml(m: AgentMessage): string {
  const highlighted = highlightReady.value === true
  const cached = markdownCache.get(m)
  if (cached != null && cached.content === m.content && cached.highlighted === highlighted) {
    return cached.html
  }
  const html = renderAssistantMarkdown(m.content)
  markdownCache.set(m, { content: m.content, highlighted, html })
  return html
}

function lastUserMessage(): AgentMessage | null {
  for (let i = messages.value.length - 1; i >= 0; i--) {
    if (messages.value[i].role === 'user') {
      return messages.value[i]
    }
  }
  return null
}

function isLastAssistant(m: AgentMessage): boolean {
  for (let i = messages.value.length - 1; i >= 0; i--) {
    if (messages.value[i].role === 'assistant') {
      return messages.value[i].id === m.id
    }
  }
  return false
}

/** 单条助手消息是否展示复制/重新生成（与全局 streaming 解耦，历史消息在新生成时仍可见） */
function showMessageActions(m: AgentMessage): boolean {
  if (m.role !== 'assistant') {
    return false
  }
  if (m.content === '') {
    return false
  }
  if (streaming.value && m.id === streamingAssistantId.value) {
    return false
  }
  return true
}

/** 取指定 assistant 气泡之前最近一条 user 消息 */
function userMessageBeforeAssistant(assistantId: string): AgentMessage | null {
  let passedAssistant = false
  for (let i = messages.value.length - 1; i >= 0; i--) {
    const row = messages.value[i]
    if (row.id === assistantId) {
      passedAssistant = true
      continue
    }
    if (passedAssistant && row.role === 'user') {
      return row
    }
  }
  return null
}

function resolveRetryScenarioId(user: AgentMessage): string | undefined {
  if (user.scenarioId != null && user.scenarioId !== '') {
    return user.scenarioId
  }
  return selectedScenarioId.value
}

/** 重新生成：重发最后一条 user 消息，追加新一轮回答（旧回答保留） */
function regenerateAnswer(): void {
  if (streaming.value) {
    message.warning(STREAMING_BUSY_HINT)
    return
  }
  const lastUser = lastUserMessage()
  if (lastUser == null) {
    return
  }
  void sendText(lastUser.content, { scenarioId: resolveRetryScenarioId(lastUser) })
}

/** 失败重试：重发该 assistant 对应的上一条 user 消息 */
function retryFailedAnswer(assistantId: string): void {
  if (streaming.value) {
    message.warning(STREAMING_BUSY_HINT)
    return
  }
  const user = userMessageBeforeAssistant(assistantId)
  if (user == null) {
    return
  }
  void sendText(user.content, { scenarioId: resolveRetryScenarioId(user) })
}

onUnmounted(() => {
  stopStream()
})
</script>

<template>
  <div class="agents-page">
    <aside class="rail">
      <div class="rail-top">
        <div class="rail-brand">
          <img class="logo-mark" :src="vastMark" alt="海量数据" width="28" height="28" />
          <span class="logo-text">Agents</span>
        </div>

        <button type="button" class="new-agent" @click="onNewAgent">
          <span class="plus">+</span>
          新建会话
        </button>

        <div
          class="session-groups"
          :class="{ 'is-scrolling': sessionListScrolling }"
          @scroll="onSessionGroupsScroll"
        >
          <div v-for="block in groupedSessions" :key="block.group" class="group">
            <div class="group-label">{{ block.label }}</div>
            <div
              v-for="s in block.items"
              :key="s.id"
              class="session-row"
              :class="{
                active: !showEmptyHome && s.id === activeSessionId,
                'menu-open': sessionMenuOpenId === s.id,
              }"
            >
              <button
                type="button"
                class="session-item"
                :class="{ active: !showEmptyHome && s.id === activeSessionId }"
                @click="loadSession(s.id)"
              >
                <span class="status-dot" :data-status="sessionStatus(s.id)" />
                <span class="session-text">
                  <span class="session-title">{{ s.title }}</span>
                  <span class="session-preview">{{ s.preview || '暂无预览' }}</span>
                  <span class="session-model">{{ sessionModelLabel(s) }}</span>
                </span>
                <span class="session-time">{{ formatSessionTime(s.updatedAt, s.pinned) }}</span>
              </button>
              <div class="session-more-wrap">
                <NDropdown
                  trigger="click"
                  placement="bottom-end"
                  :options="sessionMenuOptions(s)"
                  @select="(key) => onSessionMenuSelect(key, s)"
                  @update:show="(show) => onSessionMenuShowChange(show, s.id)"
                >
                  <button
                    type="button"
                    class="session-more"
                    aria-label="会话操作"
                    @click.stop
                  >
                    <svg width="14" height="14" viewBox="0 0 14 14" aria-hidden="true">
                      <circle cx="7" cy="2.5" r="1.15" fill="currentColor" />
                      <circle cx="7" cy="7" r="1.15" fill="currentColor" />
                      <circle cx="7" cy="11.5" r="1.15" fill="currentColor" />
                    </svg>
                  </button>
                </NDropdown>
              </div>
            </div>
          </div>
        </div>
      </div>

      <div class="rail-bottom">
        <UserAccountMenu />
      </div>
    </aside>

    <section class="workspace">
      <header class="topbar">
        <div class="topbar-left">
          <span class="crumb">Agents</span>
          <span class="crumb-sep">/</span>
          <span class="crumb-current">{{ showEmptyHome ? '新建会话' : activeTitle }}</span>
          <span
            v-if="selectedAgentDockerSandbox"
            class="vc-badge vc-badge-info"
          >Docker 沙盒</span>
        </div>
        <button type="button" class="link-admin" @click="goAdmin">后台管理</button>
      </header>

      <NAlert
        v-if="showAgentBanner || showLlmUnavailableBanner"
        type="warning"
        title="Agents/Chatbots 不可用：未指定系统对话模型"
        style="margin: 12px 20px 0"
        :bordered="false"
      >
        请在「模型管理」中指定系统对话模型。配置面仍可继续操作。
      </NAlert>

      <div v-if="showEmptyHome" class="home">
        <img class="home-mark" :src="vastMark" alt="" width="48" height="48" />
        <h1 class="home-title">要我帮你做什么？</h1>
        <p class="home-sub">选择智能体提问，也可直接开始对话</p>
        <div class="composer-stack home-composer">
          <p v-if="selectedAgentGuide" class="scenario-guide">{{ selectedAgentGuide }}</p>
          <p v-if="streaming && !viewingStreamingSession" class="bg-stream-hint">
            <span class="bg-stream-hint-dot" aria-hidden="true" />
            <span class="bg-stream-hint-text">另一会话正在生成</span>
            <button type="button" class="bg-stream-hint-action" @click="focusStreamingSession">
              查看
            </button>
            <button type="button" class="bg-stream-hint-action bg-stream-hint-stop" @click="stopStream">
              停止
            </button>
          </p>
          <div class="composer-shell">
            <NInput
              v-model:value="draft"
              type="textarea"
              :autosize="{ minRows: 3, maxRows: 8 }"
              :placeholder="composerPlaceholder"
              @keydown="onComposerKeydown"
            />
            <div class="composer-bar">
              <div class="composer-bar-left">
                <span v-if="modelSelectorHint" class="composer-hint model-hint">
                  {{ modelSelectorHint }}
                  <button
                    v-if="!hasEligibleChatModels && !agentBound"
                    type="button"
                    class="hint-link"
                    @click="goModels"
                  >
                    去模型管理
                  </button>
                </span>
                <span v-else class="composer-hint">Enter 发送 · Shift+Enter 换行</span>
              </div>
              <div class="composer-bar-right">
                <SessionAgentPicker
                  :model-value="selectedAgentId"
                  class="agent-select"
                  :agents="orchestratedAgents"
                  :disabled="agentPickerDisabled"
                  :loading="agentsLoading"
                  :can-manage="canManageAgents"
                  @update:model-value="onSelectAgent"
                  @manage="goAgentManage"
                  @create="openCreateAgent"
                  @edit="goEditAgent"
                />
                <SessionModelPicker
                  v-if="!agentBound"
                  v-model="selectedModelId"
                  class="model-select"
                  :models="chatModels"
                  :providers="providers"
                  :disabled="modelSelectorDisabled"
                  :loading="modelsLoading"
                  :placeholder="hasEligibleChatModels ? '选择对话模型' : '无可用对话模型'"
                />
                <NButton v-if="viewingStreamingSession" round secondary @click="stopStream">
                  <span class="stop-icon" aria-hidden="true">■</span>停止
                </NButton>
                <NButton
                  v-else
                  type="primary"
                  round
                  :disabled="draft.trim() === '' || streaming || (!hasEligibleChatModels && !agentBound)"
                  @click="onSend"
                >
                  运行
                </NButton>
              </div>
            </div>
          </div>
        </div>
      </div>

      <template v-else>
        <div class="messages-wrap">
          <div ref="listRef" class="messages" @scroll="onMessagesScroll" @click="onMessagesClick">
            <div class="messages-inner">
              <p v-if="messagesLoading" class="history-empty">加载历史消息…</p>
              <p v-else-if="messagesLoadError" class="history-empty">
                加载失败
                <button type="button" class="msg-action" @click="fetchSessionMessages(activeSessionId)">
                  重试
                </button>
              </p>
              <p v-else-if="historyEmpty" class="history-empty">{{ HISTORY_EMPTY_HINT }}</p>
              <div
                v-for="m in messages"
                :key="m.id"
                class="msg"
                :class="m.role === 'user' ? 'msg-user' : 'msg-assistant'"
              >
                <div v-if="m.role === 'assistant'" class="msg-head">
                  <img class="msg-avatar" :src="vastMark" alt="" width="28" height="28" />
                  <span class="msg-label">Agent</span>
                </div>
                <div v-if="m.role === 'assistant' && showThinkingBlock(m)" class="thinking-block">
                  <button
                    v-if="thinkingExpandable(m)"
                    type="button"
                    class="thinking-toggle"
                    @click="toggleThinking(m.id)"
                  >
                    <span class="tool-chevron">{{ expandedThinking[m.id] ? '▾' : '▸' }}</span>
                    <span :class="{ 'thinking-live': isThinkingLive(m) }">
                      {{ thinkingLabel(m) }}
                    </span>
                  </button>
                  <span v-else class="thinking-toggle thinking-static">
                    {{ thinkingLabel(m) }}
                  </span>
                  <div
                    v-if="thinkingExpandable(m) && expandedThinking[m.id]"
                    class="thinking-body"
                    :ref="(el) => setThinkingBodyEl(m.id, el)"
                    @scroll="onThinkingBodyScroll(m.id)"
                  >
                    <template v-if="showThinkingBodyText(m)">{{ m.thinking }}</template>
                    <span v-else-if="showThinkingDots(m)" class="thinking-dots" aria-hidden="true">
                      <i></i><i></i><i></i>
                    </span>
                  </div>
                </div>
                <div v-if="m.toolSteps != null && m.toolSteps.length > 0" class="tool-block">
                  <button type="button" class="tool-toggle" @click="toggleTools(m.id)">
                    <span class="tool-chevron">{{ isToolsExpanded(m.id) ? '▾' : '▸' }}</span>
                    工具调用 · {{ m.toolSteps.length }}
                  </button>
                  <div v-if="isToolsExpanded(m.id)" class="tool-rows">
                    <div
                      v-for="(item, idx) in toolStepsWithView(m.toolSteps)"
                      :key="`${m.id}-${idx}`"
                      class="tool-step"
                    >
                      <div class="tool-step-head">
                        <span class="tool-step-icon" aria-hidden="true">
                          <svg width="14" height="14" viewBox="0 0 24 24" fill="currentColor">
                            <path
                              d="M22.7 19.3l-1.4-1.4c.4-.9.7-1.9.7-3 0-3.9-3.1-7-7-7-1.1 0-2.1.3-3 .7L10.3 7.3c1.4-1.4 3.4-2.3 5.7-2.3 4.4 0 8 3.6 8 8 0 2.3-.9 4.3-2.3 5.7zM7 10.5L2.8 6.3 1.4 7.7l4.2 4.2L7 10.5zm12.8 7.8l-4.2-4.2-1.4 1.4 4.2 4.2 1.4-1.4zM5.5 13l-1.4 1.4 7.1 7.1 1.4-1.4L5.5 13z"
                            />
                          </svg>
                        </span>
                        <span class="tool-step-name">{{ item.view.displayName }}</span>
                        <span
                          class="tool-step-status"
                          :class="toolStepStatusClass(m, item.step)"
                        >
                          {{ toolStepStatusLabel(m, item.step) }}
                        </span>
                      </div>
                      <p
                        v-if="m.awaitingToolConfirm === true && !item.step.completed && item.view.body === ''"
                        class="tool-step-summary"
                      >
                        等待确认后执行…
                      </p>
                      <p v-else-if="toolStepStillRunning(m, item.step) && item.view.body === ''" class="tool-step-summary">
                        正在执行…
                      </p>
                      <p v-else-if="item.view.summary !== ''" class="tool-step-summary">
                        {{ item.view.summary }}
                      </p>
                      <button
                        v-if="hasToolStepDetails(item)"
                        type="button"
                        class="tool-step-detail-toggle"
                        @click="toggleToolStep(m.id, idx)"
                      >
                        <span class="tool-chevron">{{ isToolStepExpanded(m.id, idx) ? '▾' : '▸' }}</span>
                        详细结果
                      </button>
                      <div v-if="isToolStepExpanded(m.id, idx) && hasToolStepDetails(item)" class="tool-step-details">
                        <dl v-if="item.view.fields.length > 0" class="tool-step-fields">
                          <template v-for="(field, fidx) in item.view.fields" :key="fidx">
                            <dt>{{ field.label }}</dt>
                            <dd>{{ field.value }}</dd>
                          </template>
                        </dl>
                        <pre v-if="item.view.body !== ''" class="tool-step-body">{{ item.view.body }}</pre>
                      </div>
                    </div>
                  </div>
                </div>
                <div
                  v-if="m.role !== 'assistant' || showAssistantBody(m)"
                  class="msg-body"
                  :class="{ 'msg-body-md': m.role === 'assistant' }"
                >
                  <div
                    v-if="m.role === 'assistant'"
                    class="md-content"
                    :class="{ 'md-streaming': showStreamCursor(m) && m.content !== '' }"
                    v-html="assistantHtml(m)"
                  ></div>
                  <template v-else>{{ m.content }}</template>
                </div>
                <div v-if="showMessageActions(m)" class="msg-actions">
                  <NTooltip trigger="hover" placement="top">
                    <template #trigger>
                      <button
                        type="button"
                        class="msg-action-icon"
                        aria-label="复制"
                        @click="copyMessageContent(m)"
                      >
                        <svg width="16" height="16" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                          <path
                            d="M16 1H4c-1.1 0-2 .9-2 2v14h2V3h12V1zm3 4H8c-1.1 0-2 .9-2 2v14c0 1.1.9 2 2 2h11c1.1 0 2-.9 2-2V7c0-1.1-.9-2-2-2zm0 16H8V7h11v14z"
                          />
                        </svg>
                      </button>
                    </template>
                    复制
                  </NTooltip>
                  <NTooltip v-if="isLastAssistant(m)" trigger="hover" placement="top">
                    <template #trigger>
                      <button
                        type="button"
                        class="msg-action-icon"
                        aria-label="重新生成"
                        @click="regenerateAnswer"
                      >
                        <svg width="16" height="16" viewBox="0 0 24 24" fill="currentColor" aria-hidden="true">
                          <path
                            d="M17.65 6.35C16.2 4.9 14.21 4 12 4c-4.42 0-7.99 3.58-7.99 8s3.57 8 7.99 8c3.73 0 6.84-2.55 7.73-6h-2.08c-.82 2.33-3.04 4-5.65 4-3.31 0-6-2.69-6-6s2.69-6 6-6c1.66 0 3.14.69 4.22 1.78L13 11h7V4l-2.35 2.35z"
                          />
                        </svg>
                      </button>
                    </template>
                    重新生成
                  </NTooltip>
                </div>
                <div
                  v-if="m.role === 'assistant' && m.awaitingToolConfirm === true && m.pendingToolConfirms != null"
                  class="tool-confirm"
                >
                  <template
                    v-for="activeConfirm in [activeToolConfirm(m.id, m.pendingToolConfirms)]"
                    :key="activeConfirm?.id ?? 'none'"
                  >
                    <template v-if="activeConfirm != null">
                      <div class="tool-confirm-body">
                        <div class="tool-confirm-header">
                          <div class="tool-confirm-context">
                            <span class="tool-confirm-icon" aria-hidden="true">
                              <svg width="15" height="15" viewBox="0 0 24 24" fill="currentColor">
                                <path
                                  d="M22.7 19.3l-1.4-1.4c.4-.9.7-1.9.7-3 0-3.9-3.1-7-7-7-1.1 0-2.1.3-3 .7L10.3 7.3c1.4-1.4 3.4-2.3 5.7-2.3 4.4 0 8 3.6 8 8 0 2.3-.9 4.3-2.3 5.7zM7 10.5L2.8 6.3 1.4 7.7l4.2 4.2L7 10.5zm12.8 7.8l-4.2-4.2-1.4 1.4 4.2 4.2 1.4-1.4zM5.5 13l-1.4 1.4 7.1 7.1 1.4-1.4L5.5 13z"
                                />
                              </svg>
                            </span>
                            <span class="tool-confirm-item-name">{{
                              confirmToolPrimaryLabel(activeConfirm.name)
                            }}</span>
                            <code
                              v-if="confirmToolShowRawName(activeConfirm.name)"
                              class="tool-confirm-item-code"
                            >{{ activeConfirm.name }}</code>
                          </div>
                          <span
                            v-if="m.pendingToolConfirms.length > 1"
                            class="tool-confirm-progress-label"
                          >{{ toolConfirmProgressLabel(m.id, m.pendingToolConfirms.length) }}</span>
                        </div>
                        <div
                          v-if="m.pendingToolConfirms.length > 1"
                          class="tool-confirm-progress"
                          aria-label="审批进度"
                        >
                          <span
                            v-for="(item, index) in m.pendingToolConfirms"
                            :key="item.id"
                            class="tool-confirm-progress-step"
                            :class="{
                              active: (toolConfirmIndexByMsg[m.id] ?? 0) === index,
                              completed: toolConfirmDecisionsByMsg[m.id]?.[index] != null,
                            }"
                          >{{ index + 1 }}</span>
                        </div>
                        <h4 class="tool-confirm-question">
                          {{ getToolConfirmQuestion(activeConfirm.name) }}
                        </h4>
                        <div
                          class="tool-confirm-args"
                          :class="{ 'is-expanded': isToolConfirmArgsExpanded(m.id) }"
                        >
                          <button
                            type="button"
                            class="tool-confirm-args-trigger"
                            :aria-expanded="isToolConfirmArgsExpanded(m.id)"
                            @click="toggleToolConfirmArgs(m.id)"
                          >
                            <code>{{
                              getToolConfirmSummary(activeConfirm.name, activeConfirm.input)
                            }}</code>
                            <span
                              class="tool-confirm-args-chevron"
                              :class="{ 'is-expanded': isToolConfirmArgsExpanded(m.id) }"
                              aria-hidden="true"
                            >▾</span>
                          </button>
                          <pre
                            v-if="isToolConfirmArgsExpanded(m.id)"
                            class="tool-confirm-args-panel"
                          >{{ formatToolConfirmArgs(activeConfirm.input) }}</pre>
                        </div>
                      </div>
                      <div class="tool-confirm-actions">
                        <button
                          type="button"
                          class="tool-confirm-btn tool-confirm-deny"
                          :disabled="streaming"
                          @click="decideActiveToolConfirm(m.id, false)"
                        >
                          拒绝
                        </button>
                        <button
                          type="button"
                          class="tool-confirm-btn tool-confirm-allow"
                          :disabled="streaming"
                          @click="decideActiveToolConfirm(m.id, true)"
                        >
                          允许
                        </button>
                      </div>
                    </template>
                  </template>
                </div>
                <div v-else-if="m.role === 'assistant' && m.failed" class="msg-failed">
                  <div class="msg-failed-main">
                    <span class="msg-failed-label">{{ assistantFailedLabel(m) }}</span>
                    <p v-if="agentStreamErrorText(m) !== ''" class="msg-failed-detail">
                      {{ agentStreamErrorText(m) }}
                    </p>
                  </div>
                  <button type="button" class="msg-action" @click="retryFailedAnswer(m.id)">重试</button>
                </div>
              </div>
            </div>
          </div>
          <button
            v-if="showJumpToBottom"
            type="button"
            class="jump-bottom"
            aria-label="回到底部"
            @click="jumpToBottom"
          >
            <span class="jump-arrow" aria-hidden="true">↓</span>回到底部
          </button>
        </div>

        <div class="composer-dock">
          <div class="composer-stack">
            <p v-if="selectedAgentGuide" class="scenario-guide">{{ selectedAgentGuide }}</p>
            <p v-if="streaming && !viewingStreamingSession" class="bg-stream-hint">
              <span class="bg-stream-hint-dot" aria-hidden="true" />
              <span class="bg-stream-hint-text">另一会话正在生成</span>
              <button type="button" class="bg-stream-hint-action" @click="focusStreamingSession">
                查看
              </button>
              <button type="button" class="bg-stream-hint-action bg-stream-hint-stop" @click="stopStream">
                停止
              </button>
            </p>
            <div class="composer-shell">
              <NInput
                v-model:value="draft"
                type="textarea"
                :autosize="{ minRows: 2, maxRows: 6 }"
                :placeholder="composerPlaceholder"
                @keydown="onComposerKeydown"
              />
              <div class="composer-bar">
                <div class="composer-bar-left">
                  <span v-if="modelSelectorHint" class="composer-hint model-hint">
                    {{ modelSelectorHint }}
                    <button
                      v-if="!hasEligibleChatModels && !agentBound"
                      type="button"
                      class="hint-link"
                      @click="goModels"
                    >
                      去模型管理
                    </button>
                  </span>
                  <span v-else class="composer-hint">Enter 发送 · Shift+Enter 换行</span>
                </div>
                <div class="composer-bar-right">
                  <SessionAgentPicker
                    :model-value="selectedAgentId"
                    class="agent-select"
                    :agents="orchestratedAgents"
                    :disabled="agentPickerDisabled"
                    :loading="agentsLoading"
                    :can-manage="canManageAgents"
                    @update:model-value="onSelectAgent"
                    @manage="goAgentManage"
                    @create="openCreateAgent"
                    @edit="goEditAgent"
                  />
                  <SessionModelPicker
                    v-if="!agentBound"
                    v-model="selectedModelId"
                    class="model-select"
                    :models="chatModels"
                    :providers="providers"
                    :disabled="modelSelectorDisabled"
                    :loading="modelsLoading"
                    :placeholder="hasEligibleChatModels ? '选择对话模型' : '无可用对话模型'"
                  />
                  <NButton v-if="viewingStreamingSession" round secondary @click="stopStream">
                    <span class="stop-icon" aria-hidden="true">■</span>停止
                  </NButton>
                  <NButton
                    v-else
                    type="primary"
                    round
                    :disabled="draft.trim() === '' || streaming || (!hasEligibleChatModels && !agentBound)"
                    @click="onSend"
                  >
                    发送
                  </NButton>
                </div>
              </div>
            </div>
          </div>
        </div>
      </template>
    </section>

    <AgentDefinitionFormModal
      ref="agentFormModalRef"
      :can-write="canManageAgents"
      @saved="onAgentDefinitionSaved"
    />
  </div>

  <NModal
    v-model:show="renameOpen"
    preset="card"
    title="重命名会话"
    style="width: 420px; max-width: 92vw"
  >
    <NInput
      v-model:value="renameDraft"
      :maxlength="SESSION_TITLE_RENAME_MAX_CHARS"
      placeholder="输入新标题"
      @keyup.enter="submitRenameSession"
    />
    <template #footer>
      <div class="modal-footer">
        <NButton @click="closeRenameSession">取消</NButton>
        <NButton type="primary" :loading="renameSubmitting" @click="submitRenameSession">
          保存
        </NButton>
      </div>
    </template>
  </NModal>
</template>

<style scoped>
.modal-footer {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}

.agents-page {
  display: grid;
  grid-template-columns: 268px minmax(0, 1fr);
  height: 100vh;
  background: #f3f4f6;
  color: var(--vc-text);
}

.rail {
  display: flex;
  flex-direction: column;
  background: #eceef1;
  border-right: 1px solid #dfe2e6;
  min-height: 0;
}
.rail-top {
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
  padding: 12px 10px 0;
}
.rail-brand {
  display: flex;
  align-items: center;
  gap: 8px;
  padding: 6px 8px 12px;
}
.logo-mark {
  width: 28px;
  height: 28px;
  display: block;
  object-fit: contain;
  flex-shrink: 0;
}
.logo-text {
  font-size: 14px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.new-agent {
  display: flex;
  align-items: center;
  justify-content: center;
  gap: 6px;
  width: 100%;
  height: 36px;
  margin-bottom: 12px;
  border: 1px solid #d5d7db;
  border-radius: var(--vc-radius-control);
  background: #fff;
  color: var(--vc-text-strong);
  font: inherit;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
}
.new-agent:hover {
  border-color: var(--vc-accent);
  color: var(--vc-accent);
}
.plus {
  font-size: 16px;
  line-height: 1;
}
.session-groups {
  flex: 1;
  overflow: auto;
  min-height: 0;
  padding-bottom: 8px;
  /* 占位始终在，默认透明；滑动时再显色，避免显隐撑布局 */
  scrollbar-width: thin;
  scrollbar-color: transparent transparent;
}
.session-groups::-webkit-scrollbar {
  width: 6px;
  height: 6px;
}
.session-groups::-webkit-scrollbar-thumb {
  border-radius: var(--vc-radius-pill);
  background: transparent;
}
.session-groups::-webkit-scrollbar-track {
  background: transparent;
}
.session-groups.is-scrolling {
  scrollbar-color: rgba(67, 72, 91, 0.35) transparent;
}
.session-groups.is-scrolling::-webkit-scrollbar-thumb {
  background: rgba(67, 72, 91, 0.35);
}
.group {
  margin-bottom: 10px;
}
.group-label {
  padding: 6px 10px 4px;
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: #8b909a;
}
.session-row {
  position: relative;
  border-radius: var(--vc-radius-control);
}
.session-row:hover,
.session-row.active {
  background: rgba(255, 255, 255, 0.7);
}
.session-row.active {
  background: #fff;
  box-shadow: 0 0 0 1px var(--vc-accent-ring-strong);
}
.session-item {
  width: 100%;
  display: grid;
  grid-template-columns: 10px minmax(0, 1fr) auto;
  gap: 8px;
  align-items: start;
  border: 0;
  border-radius: var(--vc-radius-control);
  background: transparent;
  padding: 8px 30px 8px 10px;
  cursor: pointer;
  text-align: left;
  font: inherit;
  color: inherit;
}
.session-item:hover {
  background: transparent;
}
.session-item.active {
  background: transparent;
  box-shadow: none;
}
.session-more-wrap {
  position: absolute;
  top: 50%;
  right: 6px;
  transform: translateY(-50%);
  opacity: 0;
  pointer-events: none;
  transition: opacity 0.15s ease;
}
.session-row:hover .session-time,
.session-row.menu-open .session-time {
  opacity: 0;
}
.session-row:hover .session-more-wrap,
.session-row.menu-open .session-more-wrap {
  opacity: 1;
  pointer-events: auto;
}
.session-more {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border: 0;
  border-radius: var(--vc-radius-dense);
  background: transparent;
  color: #8b909a;
  cursor: pointer;
  padding: 0;
}
.session-more:hover {
  background: rgba(67, 72, 91, 0.08);
  color: var(--vc-text-strong);
}
.status-dot {
  width: 7px;
  height: 7px;
  margin-top: 5px;
  /* 特殊圆角豁免：圆形头像/指示点 */
  border-radius: 50%;
  background: #c0c4cc;
}
.status-dot[data-status='running'] {
  background: var(--vc-accent);
  box-shadow: 0 0 0 3px var(--vc-accent-ring-md);
}
.status-dot[data-status='done'] {
  background: #3f8f5a;
}
.session-text {
  min-width: 0;
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.session-title {
  font-size: 13px;
  font-weight: 600;
  color: var(--vc-text-strong);
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.session-preview {
  font-size: 11px;
  color: #8b909a;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.session-model {
  font-size: 10px;
  color: #a0a5ad;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.session-time {
  font-size: 10px;
  color: #9aa0a8;
  margin-top: 2px;
}
.rail-bottom {
  padding: 8px 10px 12px;
  border-top: 1px solid #dfe2e6;
}

.workspace {
  display: flex;
  flex-direction: column;
  min-width: 0;
  min-height: 0;
  background: #f7f8fa;
}
.topbar {
  height: 48px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
  border-bottom: 1px solid #e6e8ec;
  background: rgba(247, 248, 250, 0.92);
  backdrop-filter: blur(8px);
}
.topbar-left {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  font-size: 13px;
}
.crumb {
  color: #8b909a;
}
.crumb-sep {
  color: #c0c4cc;
}
.crumb-current {
  color: var(--vc-text-strong);
  font-weight: 600;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.link-admin {
  border: 0;
  background: transparent;
  color: var(--vc-accent);
  font: inherit;
  font-size: 13px;
  font-weight: 600;
  cursor: pointer;
  padding: 6px 8px;
  border-radius: var(--vc-radius-control);
}
.link-admin:hover {
  background: var(--vc-accent-wash-lg);
}

.home {
  flex: 1;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 32px 20px 80px;
}
.home-mark {
  width: 48px;
  height: 48px;
  display: block;
  margin: 0 0 18px;
  object-fit: contain;
}
.home-title {
  margin: 0;
  font-size: clamp(28px, 4vw, 40px);
  font-weight: 650;
  letter-spacing: -0.02em;
  color: var(--vc-text-strong);
  text-align: center;
}
.home-sub {
  margin: 10px 0 28px;
  font-size: 14px;
  color: #8b909a;
}

.messages-wrap {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  flex-direction: column;
}
.messages {
  flex: 1;
  overflow: auto;
  min-height: 0;
}
.jump-bottom {
  position: absolute;
  right: 24px;
  bottom: 12px;
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 32px;
  padding: 0 14px;
  border: 1px solid rgba(67, 72, 91, 0.18);
  border-radius: var(--vc-radius-pill);
  background: #fff;
  box-shadow: 0 4px 16px rgba(67, 72, 91, 0.12);
  font: inherit;
  font-size: 12px;
  color: var(--vc-text);
  cursor: pointer;
}
.jump-bottom:hover {
  border-color: var(--vc-accent);
  color: var(--vc-accent);
}
.jump-arrow {
  font-size: 13px;
  line-height: 1;
}
.messages-inner {
  width: min(760px, 100%);
  margin: 0 auto;
  padding: 24px 20px 12px;
  display: flex;
  flex-direction: column;
  gap: 22px;
}
.history-empty {
  margin: 0;
  padding: 24px 16px;
  text-align: center;
  font-size: 14px;
  color: #8b909a;
  border: 1px dashed #d5d7db;
  border-radius: var(--vc-radius-card);
  background: rgba(255, 255, 255, 0.6);
}
.msg-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.msg-avatar {
  width: 28px;
  height: 28px;
  display: block;
  object-fit: contain;
  flex-shrink: 0;
}
.msg-label {
  font-size: 11px;
  font-weight: 650;
  letter-spacing: 0.06em;
  text-transform: uppercase;
  color: var(--vc-accent);
}
.msg-body {
  white-space: pre-wrap;
  line-height: 1.65;
  font-size: 14.5px;
  color: var(--vc-text);
}
.msg-body-md {
  white-space: normal;
}
:deep(.md-content > :last-child) {
  margin-bottom: 0;
}
:deep(.md-content p) {
  margin: 0 0 8px;
}
:deep(.md-content h1),
:deep(.md-content h2),
:deep(.md-content h3),
:deep(.md-content h4) {
  margin: 14px 0 8px;
  line-height: 1.4;
  color: var(--vc-text-strong);
}
:deep(.md-content h1) { font-size: 18px; }
:deep(.md-content h2) { font-size: 16.5px; }
:deep(.md-content h3) { font-size: 15.5px; }
:deep(.md-content h4) { font-size: 14.5px; }
:deep(.md-content ul),
:deep(.md-content ol) {
  margin: 0 0 8px;
  padding-left: 22px;
}
:deep(.md-content li) {
  margin: 2px 0;
}
:deep(.md-content blockquote) {
  margin: 0 0 8px;
  padding: 4px 12px;
  border-left: 3px solid #e0dced;
  color: #6b7280;
}
:deep(.md-content a) {
  color: var(--vc-accent);
}
:deep(.md-content table) {
  margin: 0 0 8px;
  border-collapse: collapse;
  max-width: 100%;
  display: block;
  overflow-x: auto;
}
:deep(.md-content th),
:deep(.md-content td) {
  border: 1px solid #e6e8ec;
  padding: 5px 10px;
  font-size: 13.5px;
  text-align: left;
}
:deep(.md-content th) {
  background: #f5f6f8;
  font-weight: 600;
}
:deep(.md-content code) {
  font-family: 'SF Mono', Menlo, Consolas, 'Liberation Mono', monospace;
  font-size: 12.5px;
  background: rgba(103, 71, 186, 0.08);
  border-radius: var(--vc-radius-dense);
  padding: 1px 5px;
}
:deep(.md-content .md-code) {
  margin: 0 0 10px;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-control);
  background: #fafbfc;
  overflow: hidden;
}
:deep(.md-content .md-code-bar) {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 5px 10px;
  border-bottom: 1px solid #eceef2;
  background: #f5f6f8;
}
:deep(.md-content .md-code-lang) {
  font-size: 11px;
  font-weight: 600;
  letter-spacing: 0.04em;
  text-transform: uppercase;
  color: #8b909a;
}
:deep(.md-content .md-code-copy) {
  border: 0;
  background: transparent;
  font: inherit;
  font-size: 12px;
  color: #8b909a;
  cursor: pointer;
  padding: 2px 6px;
  border-radius: var(--vc-radius-dense);
}
:deep(.md-content .md-code-copy:hover) {
  background: rgba(67, 72, 91, 0.08);
  color: var(--vc-text-strong);
}
:deep(.md-content .md-code pre) {
  margin: 0;
  padding: 10px 12px;
  overflow: auto;
}
:deep(.md-content .md-code code) {
  display: block;
  background: transparent;
  border-radius: 0;
  padding: 0;
  font-size: 12.5px;
  line-height: 1.55;
  white-space: pre;
}
.md-streaming > :last-child::after {
  content: '▍';
  margin-left: 1px;
  color: var(--vc-accent);
  animation: stream-cursor-blink 1s step-end infinite;
}
.stream-cursor {
  display: inline-block;
  margin-left: 1px;
  color: var(--vc-accent);
  animation: stream-cursor-blink 1s step-end infinite;
}
@keyframes stream-cursor-blink {
  50% {
    opacity: 0;
  }
}
.msg-user {
  align-self: flex-end;
  max-width: 85%;
  padding: 10px 14px;
  /* 特殊圆角豁免：聊天气泡尾巴 */
  border-radius: 16px 16px 4px 16px;
  background: #fff;
  border: 1px solid #e6e8ec;
}
.msg-user .msg-body {
  color: var(--vc-text-strong);
}
.msg-assistant {
  align-self: stretch;
  position: relative;
}
.thinking-block {
  margin-bottom: 10px;
  border: 1px solid #e8e4f0;
  border-radius: var(--vc-radius-control);
  background: #faf9fc;
  overflow: hidden;
}
.thinking-toggle {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 8px;
  border: 0;
  background: transparent;
  padding: 8px 12px;
  font-size: 13px;
  color: #6b5f82;
  cursor: pointer;
  text-align: left;
}
.thinking-toggle:hover {
  background: rgba(107, 95, 130, 0.06);
}
.thinking-live {
  color: var(--vc-accent);
  animation: thinking-label-pulse 1.6s ease-in-out infinite;
}
@keyframes thinking-label-pulse {
  50% {
    opacity: 0.55;
  }
}
.thinking-body {
  padding: 0 12px 10px;
  white-space: pre-wrap;
  line-height: 1.55;
  font-size: 13px;
  color: #6b7280;
  max-height: 240px;
  overflow-y: auto;
}
.thinking-dots {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 6px 0 8px;
  min-height: 1.55em;
}
.thinking-dots i {
  display: inline-block;
  width: 5px;
  height: 5px;
  /* 特殊圆角豁免：圆形头像/指示点 */
  border-radius: 50%;
  background: #9ca3af;
  animation: thinking-dot-bounce 1.2s ease-in-out infinite;
}
.thinking-dots i:nth-child(2) {
  animation-delay: 0.15s;
}
.thinking-dots i:nth-child(3) {
  animation-delay: 0.3s;
}
@keyframes thinking-dot-bounce {
  0%,
  60%,
  100% {
    transform: translateY(0);
    opacity: 0.4;
  }
  30% {
    transform: translateY(-4px);
    opacity: 1;
  }
}
.thinking-placeholder {
  color: #9ca3af;
  font-style: italic;
}
.tool-block {
  margin-top: 10px;
  border: 1px solid #dfe5ee;
  border-radius: var(--vc-radius-control);
  background: #f8fafc;
  overflow: hidden;
}
.tool-toggle {
  width: 100%;
  display: flex;
  align-items: center;
  gap: 8px;
  border: 0;
  background: #f1f5f9;
  padding: 8px 12px;
  font: inherit;
  font-size: 12px;
  font-weight: 600;
  color: #475569;
  cursor: pointer;
  text-align: left;
}
.tool-toggle:hover {
  background: #e8eef5;
}
.tool-chevron {
  color: #8b909a;
  width: 12px;
}
.tool-rows {
  border-top: 1px solid #dfe5ee;
  padding: 10px 12px 12px;
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.tool-step {
  padding: 10px 12px;
  border-radius: var(--vc-radius-control);
  background: #fff;
  border: 1px solid #e8ecf0;
}
.tool-step-head {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
}
.tool-step-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 22px;
  height: 22px;
  border-radius: var(--vc-radius-dense);
  background: #eef2ff;
  color: #4f46e5;
  flex-shrink: 0;
}
.tool-step-name {
  font-size: 13px;
  font-weight: 600;
  color: var(--vc-text-strong);
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tool-step-status {
  margin-left: auto;
  flex-shrink: 0;
  font-size: 11px;
  line-height: 1.4;
  padding: 2px 8px;
  border-radius: var(--vc-radius-pill);
}
.tool-step-status-running {
  background: #eef2ff;
  color: #4f46e5;
  animation: tool-status-pulse 1.4s ease-in-out infinite;
}
.tool-step-status-done {
  background: #ecfdf5;
  color: #059669;
}
.tool-step-status-stopped {
  background: #f1f5f9;
  color: #64748b;
}
.tool-step-status-confirm {
  background: #fff7ed;
  color: #c2410c;
}
@keyframes tool-status-pulse {
  50% {
    opacity: 0.65;
  }
}
.tool-step-summary {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: #64748b;
}
.tool-step-detail-toggle {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-top: 6px;
  padding: 0;
  border: none;
  background: none;
  font-size: 12px;
  line-height: 1.4;
  color: #64748b;
  cursor: pointer;
}
.tool-step-detail-toggle:hover {
  color: var(--vc-text-strong);
}
.tool-step-details {
  margin-top: 6px;
}
.tool-step-fields {
  margin: 8px 0 0;
  display: grid;
  grid-template-columns: auto 1fr;
  gap: 4px 12px;
  font-size: 12px;
  line-height: 1.45;
}
.tool-step-fields dt {
  color: #94a3b8;
  font-weight: 500;
}
.tool-step-fields dd {
  margin: 0;
  color: var(--vc-text);
  word-break: break-word;
}
.tool-step-body {
  margin: 8px 0 0;
  padding: 8px 10px;
  max-height: 160px;
  overflow: auto;
  border-radius: var(--vc-radius-dense);
  background: #f4f6f8;
  border: 1px solid #e6e8ec;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 11.5px;
  line-height: 1.5;
  color: #374151;
  white-space: pre-wrap;
  word-break: break-word;
}
.msg-actions {
  display: flex;
  align-items: center;
  justify-content: flex-start;
  gap: 2px;
  margin-top: 6px;
}
.msg-action-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 28px;
  height: 28px;
  border: 0;
  border-radius: var(--vc-radius-dense);
  background: transparent;
  color: #8b909a;
  cursor: pointer;
  padding: 0;
  flex-shrink: 0;
}
.msg-action-icon:hover {
  background: rgba(67, 72, 91, 0.08);
  color: var(--vc-text-strong);
}
.msg-action-icon svg {
  display: block;
}
.msg-action {
  border: 0;
  background: transparent;
  padding: 4px 8px;
  border-radius: var(--vc-radius-dense);
  font: inherit;
  font-size: 12px;
  color: #8b909a;
  cursor: pointer;
}
.msg-action:hover {
  background: rgba(67, 72, 91, 0.06);
  color: var(--vc-text-strong);
}
.tool-confirm {
  display: flex;
  flex-direction: column;
  margin-top: 10px;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  box-shadow: 0 2px 8px rgba(15, 23, 42, 0.04);
  overflow: hidden;
}
.tool-confirm-body {
  padding: 14px 16px 8px;
}
.tool-confirm-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 10px;
  margin-bottom: 10px;
}
.tool-confirm-context {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  color: #8b909a;
  font-size: 13px;
  font-weight: 500;
}
.tool-confirm-icon {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  flex-shrink: 0;
  color: #8b909a;
}
.tool-confirm-item-name {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: #5b6170;
}
.tool-confirm-item-code {
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 11px;
  color: #a0a6b0;
}
.tool-confirm-progress-label {
  flex-shrink: 0;
  color: #8b909a;
  font-size: 12px;
}
.tool-confirm-progress {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-bottom: 10px;
}
.tool-confirm-progress-step {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-pill);
  background: #f8f9fb;
  color: #8b909a;
  font-size: 12px;
  font-weight: 600;
}
.tool-confirm-progress-step.active {
  border-color: color-mix(in srgb, var(--vc-accent) 45%, #e6e8ec);
  background: color-mix(in srgb, var(--vc-accent) 10%, #fff);
  color: var(--vc-accent);
}
.tool-confirm-progress-step.completed {
  border-color: #d5d8de;
  background: #eceef2;
  color: #5b6170;
}
.tool-confirm-question {
  margin: 0 0 12px;
  font-size: 15px;
  font-weight: 600;
  line-height: 1.5;
  color: var(--vc-text-strong);
}
.tool-confirm-args {
  width: 100%;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-control);
  background: #f8f9fb;
  overflow: hidden;
}
.tool-confirm-args.is-expanded .tool-confirm-args-trigger {
  border-bottom: 1px solid #e6e8ec;
}
.tool-confirm-args-trigger {
  display: flex;
  align-items: center;
  gap: 10px;
  width: 100%;
  min-height: 42px;
  padding: 10px 12px;
  border: 0;
  background: transparent;
  color: #5b6170;
  text-align: left;
  cursor: pointer;
}
.tool-confirm-args-trigger:hover {
  background: #f1f2f5;
}
.tool-confirm-args-trigger code {
  flex: 1;
  min-width: 0;
  overflow: hidden;
  color: var(--vc-text-strong);
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 13px;
  line-height: 1.55;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.tool-confirm-args-chevron {
  flex-shrink: 0;
  color: #8b909a;
  font-size: 12px;
  transition: transform 0.2s ease;
}
.tool-confirm-args-chevron.is-expanded {
  transform: rotate(180deg);
}
.tool-confirm-args-panel {
  box-sizing: border-box;
  max-height: 300px;
  margin: 0;
  padding: 12px;
  overflow: auto;
  background: #fafbfc;
  color: #5b6170;
  font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace;
  font-size: 12px;
  line-height: 1.6;
  white-space: pre-wrap;
  overflow-wrap: anywhere;
}
.tool-confirm-detail {
  margin: 6px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: #8b909a;
  word-break: break-word;
}
.tool-confirm-actions {
  display: flex;
  justify-content: flex-end;
  flex-wrap: wrap;
  gap: 8px;
  padding: 8px 16px 14px;
}
.tool-confirm-btn {
  min-width: 72px;
  border: 1px solid transparent;
  border-radius: var(--vc-radius-dense);
  padding: 7px 16px;
  font: inherit;
  font-size: 13px;
  font-weight: 500;
  line-height: 1.2;
  cursor: pointer;
  transition: background-color 0.15s ease, border-color 0.15s ease, color 0.15s ease;
}
.tool-confirm-btn:disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.tool-confirm-allow {
  background: var(--vc-accent);
  color: #fff;
}
.tool-confirm-allow:hover:not(:disabled) {
  filter: brightness(0.92);
}
.tool-confirm-deny {
  background: #f5f6f8;
  border-color: #e6e8ec;
  color: #5b6170;
}
.tool-confirm-deny:hover:not(:disabled) {
  background: #eceef2;
  color: var(--vc-text-strong);
}
.msg-failed {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-top: 8px;
  padding: 8px 12px;
  border: 1px dashed #e5b9b4;
  border-radius: var(--vc-radius-control);
  background: #fdf6f5;
}
.msg-failed-main {
  flex: 1;
  min-width: 0;
}
.msg-failed-label {
  font-size: 13px;
  color: #b3554a;
}
.msg-failed-detail {
  margin: 4px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: #9a4a40;
  word-break: break-word;
}

.composer-dock {
  padding: 8px 20px 20px;
}
.composer-stack {
  width: min(760px, 100%);
  margin: 0 auto;
  display: flex;
  flex-direction: column;
  align-items: stretch;
  gap: 10px;
}
.home-composer.composer-stack {
  width: min(720px, 100%);
}
.composer-shell {
  width: 100%;
  margin: 0;
  background: #fff;
  border: 1px solid #e1e4e8;
  border-radius: var(--vc-radius-card);
  box-shadow: 0 8px 28px rgba(67, 72, 91, 0.06);
  padding: 10px 12px 10px;
}
.scenario-bar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  justify-content: center;
  gap: 8px;
}
.scenario-chip {
  box-sizing: border-box;
  display: inline-flex;
  align-items: center;
  height: 30px;
  padding: 0 12px;
  margin: 0;
  border-radius: var(--vc-radius-pill);
  border: 1px solid rgba(67, 72, 91, 0.18);
  background: #fff;
  font-weight: 500;
  font-size: 13px;
  line-height: 1;
  font-family: inherit;
  color: var(--vc-text);
  cursor: pointer;
  white-space: nowrap;
  transition:
    color 0.15s ease,
    background-color 0.15s ease,
    border-color 0.15s ease;
}
.scenario-chip:hover {
  border-color: rgba(67, 72, 91, 0.35);
  background: rgba(67, 72, 91, 0.04);
}
.scenario-chip:active {
  background: rgba(67, 72, 91, 0.08);
}
.scenario-chip-active {
  color: var(--vc-accent-pressed);
  border-color: rgba(var(--vc-accent-rgb), 0.45);
  background: var(--vc-accent-wash-lg);
}
.scenario-chip-active:hover {
  border-color: var(--vc-accent);
  background: var(--vc-accent-soft);
}
.scenario-chip-disabled {
  opacity: 0.55;
  cursor: not-allowed;
}
.scenario-chip-disabled:hover,
.scenario-chip-disabled:active {
  border-color: rgba(67, 72, 91, 0.18);
  background: #fff;
}
.scenario-guide {
  margin: 0;
  font-size: 12px;
  line-height: 1.4;
  color: #8b909a;
  text-align: center;
}
.bg-stream-hint {
  display: flex;
  align-items: center;
  justify-content: center;
  flex-wrap: wrap;
  gap: 8px 12px;
  margin: 0 0 10px;
  padding: 10px 14px;
  border-radius: var(--vc-radius-control);
  border: 1px solid rgba(var(--vc-accent-rgb), 0.35);
  background: var(--vc-accent-wash-lg);
  font-size: 13px;
  line-height: 1.4;
  color: var(--vc-text-strong);
  text-align: center;
}
.bg-stream-hint-dot {
  width: 8px;
  height: 8px;
  /* 特殊圆角豁免：圆形头像/指示点 */
  border-radius: 50%;
  background: var(--vc-accent);
  box-shadow: 0 0 0 3px var(--vc-accent-ring-md);
  flex-shrink: 0;
}
.bg-stream-hint-text {
  font-weight: 600;
}
.bg-stream-hint-action {
  margin: 0;
  padding: 2px 10px;
  border: 1px solid rgba(var(--vc-accent-rgb), 0.4);
  border-radius: var(--vc-radius-pill);
  background: #fff;
  color: var(--vc-accent);
  font-size: 12px;
  font-weight: 600;
  line-height: 1.6;
  cursor: pointer;
}
.bg-stream-hint-action:hover {
  border-color: var(--vc-accent);
  background: var(--vc-accent-soft);
}
.bg-stream-hint-stop {
  color: #c0392b;
  border-color: rgba(192, 57, 43, 0.35);
}
.bg-stream-hint-stop:hover {
  border-color: #c0392b;
  background: rgba(192, 57, 43, 0.08);
}
.composer-bar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  margin-top: 8px;
  padding: 0 4px;
}
.composer-bar-left {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
  flex: 1;
}
.composer-bar-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}
.composer-bar-right :deep(.n-button) {
  --n-height: 34px;
  height: 34px;
}
.model-select {
  flex-shrink: 0;
  display: inline-flex;
  align-items: center;
  height: 34px;
}
.model-hint {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  min-width: 0;
}
.hint-link {
  margin: 0;
  padding: 0;
  border: 0;
  background: none;
  color: var(--vc-accent);
  cursor: pointer;
  font: inherit;
  text-decoration: underline;
  text-underline-offset: 2px;
}
.composer-hint {
  font-size: 12px;
  color: #9aa0a8;
}
.stop-icon {
  display: inline-block;
  width: 9px;
  height: 9px;
  margin-right: 6px;
  border-radius: 2px;
  background: currentColor;
  vertical-align: middle;
}
:deep(.composer-shell .n-input) {
  --n-border: transparent !important;
  --n-border-hover: transparent !important;
  --n-border-focus: transparent !important;
  --n-box-shadow-focus: none !important;
}

@media (max-width: 900px) {
  .agents-page {
    grid-template-columns: 1fr;
    grid-template-rows: minmax(200px, 34vh) 1fr;
    height: auto;
    min-height: 100vh;
  }
  .rail {
    border-right: 0;
    border-bottom: 1px solid #dfe2e6;
  }
}
</style>
