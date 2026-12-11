import { businessHttp } from '@/api/http'
import type {
  AgentMessage,
  AgentPendingToolConfirm,
  AgentSessionMeta,
  AgentToolStep,
} from '@/agents/sessionStore'

export interface AgentSessionsListResponse {
  historyEnabled: boolean
  items: AgentSessionMetaDto[]
}

export interface AgentSessionMetaDto {
  id: string
  title: string
  preview: string
  updatedAt: number
  scenarioId?: string
  agentId?: string
  pinned?: boolean
  modelId?: string
  modelName?: string
  providerName?: string
}

export interface AgentSessionMessagesResponse {
  items: AgentSessionMessageDto[]
}

export interface AgentSessionMessageDto {
  id: string
  role: 'user' | 'assistant'
  content: string
  thinkingMs?: number
  toolSteps?: AgentToolStep[]
  scenarioId?: string
  failed?: boolean
  errorCode?: string
  errorMessage?: string
  /** HITL：finish_reason=asking 时由服务端还原 */
  awaitingToolConfirm?: boolean
  pendingToolConfirms?: AgentPendingToolConfirmDto[]
}

export interface AgentPendingToolConfirmDto {
  id: string
  interruptId: string
  name: string
  input?: Record<string, unknown>
}

export async function listAgentSessions(limit?: number): Promise<AgentSessionsListResponse> {
  const response = await businessHttp.get<AgentSessionsListResponse>('/agent/sessions', {
    params: limit == null ? undefined : { limit },
  })
  return response.data
}

export async function getAgentSessionMessages(
  sessionId: string,
  limit?: number,
): Promise<AgentSessionMessagesResponse> {
  const response = await businessHttp.get<AgentSessionMessagesResponse>(
    `/agent/sessions/${encodeURIComponent(sessionId)}/messages`,
    { params: limit == null ? undefined : { limit } },
  )
  return response.data
}

export async function patchAgentSession(
  sessionId: string,
  body: { pinned?: boolean; title?: string },
): Promise<void> {
  await businessHttp.patch(`/agent/sessions/${encodeURIComponent(sessionId)}`, body)
}

export async function deleteAgentSession(sessionId: string): Promise<void> {
  await businessHttp.delete(`/agent/sessions/${encodeURIComponent(sessionId)}`)
}

export function toSessionMeta(dto: AgentSessionMetaDto): AgentSessionMeta {
  const meta: AgentSessionMeta = {
    id: dto.id,
    title: dto.title,
    preview: dto.preview,
    updatedAt: dto.updatedAt,
  }
  if (dto.scenarioId != null && dto.scenarioId !== '') {
    meta.scenarioId = dto.scenarioId
  }
  if (dto.agentId != null && dto.agentId !== '') {
    meta.agentId = dto.agentId
  }
  if (dto.pinned === true) {
    meta.pinned = true
  }
  if (dto.modelId != null && dto.modelId !== '') {
    meta.modelId = dto.modelId
  }
  if (dto.modelName != null && dto.modelName !== '') {
    meta.modelName = dto.modelName
  }
  if (dto.providerName != null && dto.providerName !== '') {
    meta.providerName = dto.providerName
  }
  return meta
}

export function toAgentMessage(dto: AgentSessionMessageDto): AgentMessage {
  const msg: AgentMessage = {
    id: dto.id,
    role: dto.role,
    content: dto.content ?? '',
  }
  if (dto.thinkingMs != null) {
    msg.thinkingMs = dto.thinkingMs
  }
  if (dto.toolSteps != null && dto.toolSteps.length > 0) {
    msg.toolSteps = dto.toolSteps
  }
  if (dto.scenarioId != null && dto.scenarioId !== '') {
    msg.scenarioId = dto.scenarioId
  }
  if (dto.failed === true) {
    msg.failed = true
  }
  if (dto.errorCode != null && dto.errorCode !== '') {
    msg.errorCode = dto.errorCode
  }
  if (dto.errorMessage != null && dto.errorMessage !== '') {
    msg.errorMessage = dto.errorMessage
  }
  const pending = normalizePendingConfirms(dto.pendingToolConfirms)
  if (dto.awaitingToolConfirm === true && pending.length > 0) {
    msg.awaitingToolConfirm = true
    msg.pendingToolConfirms = pending
  }
  return msg
}

function normalizePendingConfirms(
  raw: AgentPendingToolConfirmDto[] | undefined,
): AgentPendingToolConfirm[] {
  if (raw == null || raw.length === 0) {
    return []
  }
  const out: AgentPendingToolConfirm[] = []
  for (const item of raw) {
    if (item == null) {
      continue
    }
    const interruptId = typeof item.interruptId === 'string' ? item.interruptId.trim() : ''
    if (interruptId === '') {
      continue
    }
    const id = typeof item.id === 'string' && item.id.trim() !== '' ? item.id.trim() : interruptId
    const name = typeof item.name === 'string' && item.name.trim() !== '' ? item.name.trim() : id
    const input =
      item.input != null && typeof item.input === 'object' && !Array.isArray(item.input)
        ? item.input
        : {}
    out.push({ id, interruptId, name, input })
  }
  return out
}
