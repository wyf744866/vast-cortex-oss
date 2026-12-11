import { SseLineParser } from '@/agents/parseSseEvents'
import {
  BUSINESS_API_PREFIX,
  DEFAULT_TENANT_ID,
  SESSION_ID_HEADER,
  TENANT_ID_HEADER,
  TOKEN_STORAGE_KEY,
} from '@/constants'

export class AgentHttpError extends Error {
  readonly status: number
  readonly code: string

  constructor(status: number, code: string, message: string) {
    super(message)
    this.name = 'AgentHttpError'
    this.status = status
    this.code = code
  }
}

export interface AgentStreamEvent {
  /** AG-UI 事件 type（如 RUN_STARTED）；无 type 时回退 SSE event 名 */
  event: string
  data: Record<string, unknown>
}

/** AG-UI resume 项：payload.approved 表示批准/拒绝 */
export interface AgentSessionResumeItem {
  interruptId: string
  status: 'resolved' | 'cancelled'
  payload?: { approved: boolean; reason?: string }
}

export interface PostAgentSessionStreamOptions {
  message: string
  /** 客户端生成的本轮 runId，与 RUN_STARTED 对齐 */
  runId: string
  scenarioId?: string
  /** 目录 chat 模型 id；省略则跟随系统 default；与 agentId 互斥 */
  modelId?: string
  /** 编排 Agent id；首轮绑定后会话锁定 */
  agentId?: string
  /** HITL：覆盖上一轮全部未决 interrupt */
  resume?: AgentSessionResumeItem[]
  sessionId: string
  signal?: AbortSignal
  onEvent: (event: AgentStreamEvent) => void
}

function readToken(): string {
  const value = sessionStorage.getItem(TOKEN_STORAGE_KEY)
  if (value == null) {
    return ''
  }
  return value
}

async function parseErrorBody(response: Response): Promise<{ error: string; message: string }> {
  try {
    const body = (await response.json()) as { error?: string; message?: string }
    let code = 'internal_error'
    let message = response.statusText
    if (typeof body.error === 'string' && body.error !== '') {
      code = body.error
    }
    if (typeof body.message === 'string' && body.message !== '') {
      message = body.message
    }
    return { error: code, message }
  } catch {
    let message = response.statusText
    if (message === '') {
      message = 'request failed'
    }
    return { error: 'internal_error', message }
  }
}

function dispatchParsedEvent(onEvent: (event: AgentStreamEvent) => void, parsed: { event: string; data: string }): void {
  let data: Record<string, unknown> = {}
  try {
    data = JSON.parse(parsed.data) as Record<string, unknown>
  } catch {
    data = { raw: parsed.data }
  }
  // AG-UI：无 SSE event 名，靠 JSON type 区分
  let eventName = parsed.event
  if (typeof data.type === 'string' && data.type !== '') {
    eventName = data.type
  }
  onEvent({ event: eventName, data })
}

export async function postAgentSessionStream(options: PostAgentSessionStreamOptions): Promise<void> {
  const token = readToken()
  const headers: Record<string, string> = {
    'Content-Type': 'application/json',
    Accept: 'text/event-stream',
    [TENANT_ID_HEADER]: DEFAULT_TENANT_ID,
    [SESSION_ID_HEADER]: options.sessionId,
  }
  if (token !== '') {
    headers.Authorization = `Bearer ${token}`
  }

  const body: {
    runId: string
    message?: string
    scenarioId?: string
    modelId?: string
    agentId?: string
    resume?: AgentSessionResumeItem[]
  } = { runId: options.runId }

  const isResume = options.resume != null && options.resume.length > 0
  if (isResume) {
    body.resume = options.resume
  } else {
    body.message = options.message
  }
  if (options.scenarioId != null && options.scenarioId !== '') {
    body.scenarioId = options.scenarioId
  }
  if (options.agentId != null && options.agentId !== '') {
    body.agentId = options.agentId
  } else if (options.modelId != null && options.modelId !== '') {
    body.modelId = options.modelId
  }

  const response = await fetch(`${BUSINESS_API_PREFIX}/agent/sessions`, {
    method: 'POST',
    headers,
    body: JSON.stringify(body),
    signal: options.signal,
  })

  if (!response.ok) {
    const err = await parseErrorBody(response)
    throw new AgentHttpError(response.status, err.error, err.message)
  }

  const reader = response.body?.getReader()
  if (reader == null) {
    throw new Error('response body is not readable')
  }

  const onAbort = (): void => {
    void reader.cancel().catch(() => {
      /* ignore */
    })
  }
  if (options.signal != null) {
    if (options.signal.aborted) {
      onAbort()
      throw new DOMException('The operation was aborted.', 'AbortError')
    }
    options.signal.addEventListener('abort', onAbort, { once: true })
  }

  try {
    const decoder = new TextDecoder()
    const parser = new SseLineParser()

    while (true) {
      const { done, value } = await reader.read()
      if (done) {
        break
      }
      const chunk = decoder.decode(value, { stream: true })
      const parsedEvents = parser.pushChunk(chunk)
      for (const item of parsedEvents) {
        dispatchParsedEvent(options.onEvent, item)
      }
    }

    const trailing = parser.finish()
    for (const item of trailing) {
      dispatchParsedEvent(options.onEvent, item)
    }
  } finally {
    if (options.signal != null) {
      options.signal.removeEventListener('abort', onAbort)
    }
  }
}
