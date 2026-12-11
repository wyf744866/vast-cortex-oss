import { AGENT_SESSIONS_STORAGE_KEY } from '@/constants'

export interface AgentToolStep {
  name: string
  detail: string
  completed: boolean
  /** AG-UI toolCallId；用于 RESULT 对齐，历史恢复通常无 */
  toolCallId?: string
}

/** AG-UI RUN_FINISHED interrupt 下发的待确认工具调用 */
export interface AgentPendingToolConfirm {
  /** 工具调用 id（展示 / 对齐 toolCallId） */
  id: string
  /** AG-UI interrupt id，resume 时回传 */
  interruptId: string
  name: string
  input: Record<string, unknown>
}

export interface AgentMessage {
  id: string
  role: 'user' | 'assistant'
  content: string
  /** 模型思考过程（thinking_delta 累积；历史恢复通常无正文） */
  thinking?: string
  /** 首个 thinking_delta 到达时间（ms）；历史恢复通常无 */
  thinkingStartedAt?: number
  /** 首个非 thinking 事件到达时间（ms）；历史恢复通常无 */
  thinkingEndedAt?: number
  /** 历史恢复用：服务端落库的思考耗时（ms） */
  thinkingMs?: number
  /** 流内 error 终止标记（失败内联态） */
  failed?: boolean
  /** SSE error 事件 error 字段 */
  errorCode?: string
  /** SSE error 事件 message 字段 */
  errorMessage?: string
  toolSteps?: AgentToolStep[]
  /** 等待用户确认的工具调用（流内或历史 finish_reason=asking 恢复） */
  pendingToolConfirms?: AgentPendingToolConfirm[]
  /** 是否仍待用户点允许/拒绝 */
  awaitingToolConfirm?: boolean
  scenarioId?: string
}

export interface AgentSessionMeta {
  id: string
  title: string
  preview: string
  updatedAt: number
  scenarioId?: string
  pinned?: boolean
  /** 会话当前选用的目录模型；空表示跟随系统 default */
  modelId?: string
  modelName?: string
  providerName?: string
  /** 绑定的编排 Agent；有值时不可换模型 / 场景 */
  agentId?: string
}

export type AgentSessionTimeGroup = 'pinned' | 'today' | 'yesterday' | 'earlier'

export interface AgentSessionGroupBlock {
  group: AgentSessionTimeGroup
  label: string
  items: AgentSessionMeta[]
}

export const AGENT_SESSION_GROUP_LABELS: Record<AgentSessionTimeGroup, string> = {
  pinned: '置顶',
  today: '今天',
  yesterday: '昨天',
  earlier: '更早',
}

const SESSION_GROUP_ORDER: AgentSessionTimeGroup[] = ['pinned', 'today', 'yesterday', 'earlier']

/** 会话正文：本次访问缓存（服务端为真源）；无库降级时元数据走 sessionStorage */
const messagesBySessionId = new Map<string, AgentMessage[]>()

export function loadSessionMetas(): AgentSessionMeta[] {
  const raw = sessionStorage.getItem(AGENT_SESSIONS_STORAGE_KEY)
  if (raw == null || raw === '') {
    return []
  }
  try {
    const parsed = JSON.parse(raw) as unknown
    if (!Array.isArray(parsed)) {
      return []
    }
    const result: AgentSessionMeta[] = []
    for (const item of parsed) {
      if (item == null || typeof item !== 'object') {
        continue
      }
      const row = item as Record<string, unknown>
      if (typeof row.id !== 'string' || row.id === '') {
        continue
      }
      const title = typeof row.title === 'string' ? row.title : '新会话'
      const preview = typeof row.preview === 'string' ? row.preview : ''
      const updatedAt = typeof row.updatedAt === 'number' ? row.updatedAt : Date.now()
      let scenarioId: string | undefined
      if (typeof row.scenarioId === 'string' && row.scenarioId !== '') {
        scenarioId = row.scenarioId
      }
      let pinned: boolean | undefined
      if (row.pinned === true) {
        pinned = true
      }
      const meta: AgentSessionMeta = { id: row.id, title, preview, updatedAt, scenarioId, pinned }
      result.push(meta)
    }
    return result
  } catch {
    return []
  }
}

export function saveSessionMetas(sessions: AgentSessionMeta[]): void {
  sessionStorage.setItem(AGENT_SESSIONS_STORAGE_KEY, JSON.stringify(sessions))
}

export function getSessionMessages(sessionId: string): AgentMessage[] {
  const cached = messagesBySessionId.get(sessionId)
  if (cached == null) {
    return []
  }
  return [...cached]
}

export function setSessionMessages(sessionId: string, messages: AgentMessage[]): void {
  messagesBySessionId.set(sessionId, [...messages])
}

export function removeSessionMessages(sessionId: string): void {
  messagesBySessionId.delete(sessionId)
}

function resolveTimeGroup(session: AgentSessionMeta, now: Date): AgentSessionTimeGroup {
  if (session.pinned === true) {
    return 'pinned'
  }
  const date = new Date(session.updatedAt)
  if (date.toDateString() === now.toDateString()) {
    return 'today'
  }
  const yesterday = new Date(now)
  yesterday.setDate(yesterday.getDate() - 1)
  if (date.toDateString() === yesterday.toDateString()) {
    return 'yesterday'
  }
  return 'earlier'
}

function sortByUpdatedDesc(a: AgentSessionMeta, b: AgentSessionMeta): number {
  return b.updatedAt - a.updatedAt
}

export function groupSessionMetas(sessions: AgentSessionMeta[]): AgentSessionGroupBlock[] {
  const now = new Date()
  const buckets: Record<AgentSessionTimeGroup, AgentSessionMeta[]> = {
    pinned: [],
    today: [],
    yesterday: [],
    earlier: [],
  }
  for (const s of sessions) {
    const group = resolveTimeGroup(s, now)
    buckets[group].push(s)
  }
  const result: AgentSessionGroupBlock[] = []
  for (const group of SESSION_GROUP_ORDER) {
    const items = buckets[group]
    if (items.length === 0) {
      continue
    }
    items.sort(sortByUpdatedDesc)
    result.push({
      group,
      label: AGENT_SESSION_GROUP_LABELS[group],
      items,
    })
  }
  return result
}

export function findMostRecentSession(sessions: AgentSessionMeta[]): AgentSessionMeta | null {
  let best: AgentSessionMeta | null = null
  for (const s of sessions) {
    if (best == null || s.updatedAt > best.updatedAt) {
      best = s
    }
  }
  return best
}

export function formatSessionTime(updatedAt: number, pinned?: boolean): string {
  if (pinned === true) {
    return '置顶'
  }
  const now = Date.now()
  const diffMs = now - updatedAt
  if (diffMs < 60_000) {
    return '刚刚'
  }
  const date = new Date(updatedAt)
  const today = new Date()
  if (date.toDateString() === today.toDateString()) {
    const hours = String(date.getHours()).padStart(2, '0')
    const minutes = String(date.getMinutes()).padStart(2, '0')
    return `${hours}:${minutes}`
  }
  const yesterday = new Date(today)
  yesterday.setDate(yesterday.getDate() - 1)
  if (date.toDateString() === yesterday.toDateString()) {
    return '昨天'
  }
  return `${date.getMonth() + 1}/${date.getDate()}`
}
