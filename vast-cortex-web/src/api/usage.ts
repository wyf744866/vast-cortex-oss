import http from '@/api/http'

export interface UsageKpi {
  total: number
  successRate: number | null
  totalTokens: number | null
  avgLatencyMs: number | null
}

export interface UsageTrendPoint {
  day: string
  gatewayCalls: number
  agentRuns: number
  gatewayTokens: number | null
  agentTokens: number | null
}

export interface UsageRankItem {
  name: string | null
  agentId?: string | null
  resolvedModel?: string | null
  calls?: number
  runs?: number
  successRate?: number | null
  totalTokens?: number | null
  avgLatencyMs?: number | null
}

export interface UsageSummary {
  from: string
  to: string
  gateway: UsageKpi | null
  agent: UsageKpi
  trend: UsageTrendPoint[]
  rankings: {
    apiKeys: UsageRankItem[]
    aliases: UsageRankItem[]
    agents: UsageRankItem[]
    users: UsageRankItem[]
  }
}

export interface GatewayUsageLogItem {
  id: string | null
  requestId: string | null
  apiKeyId: string | null
  apiKeyName: string | null
  endpoint: string | null
  requestedAlias: string | null
  resolvedProvider: string | null
  resolvedModel: string | null
  stream: boolean | null
  status: string | null
  httpStatus: number | null
  errorCode: string | null
  promptTokens: number | null
  completionTokens: number | null
  totalTokens: number | null
  latencyMs: number | null
  createdAt: string | null
}

export interface AgentRunAuditItem {
  id: string | null
  runId: string | null
  sessionId: string | null
  source: string | null
  agentId: string | null
  agentName: string | null
  userId: string | null
  endUserId: string | null
  apiKeyName: string | null
  sandboxMode: string | null
  status: string | null
  errorCode: string | null
  toolCallCount: number | null
  toolSummary: Array<{ name: string; success: number; failure: number }>
  promptTokens: number | null
  completionTokens: number | null
  totalTokens: number | null
  latencyMs: number | null
  startedAt: string | null
  finishedAt: string | null
}

export interface UsagePage<T> {
  items: T[]
  total: number
  page: number
  pageSize: number
}

export interface UsageQueryParams {
  from?: string
  to?: string
  page?: number
  pageSize?: number
  apiKeyName?: string
  requestedAlias?: string
  endpoint?: string
  status?: string
  source?: string
  agentId?: string
  userId?: string
}

export async function fetchUsageSummary(params: UsageQueryParams = {}): Promise<UsageSummary> {
  const { data } = await http.get<UsageSummary>('/usage/summary', { params })
  return data
}

export async function fetchGatewayLogs(
  params: UsageQueryParams = {},
): Promise<UsagePage<GatewayUsageLogItem>> {
  const { data } = await http.get<UsagePage<GatewayUsageLogItem>>('/usage/gateway-logs', { params })
  return data
}

export async function fetchAgentRuns(
  params: UsageQueryParams = {},
): Promise<UsagePage<AgentRunAuditItem>> {
  const { data } = await http.get<UsagePage<AgentRunAuditItem>>('/usage/agent-runs', { params })
  return data
}

/** 无 Token 展示为破折号，禁止把 null 显示成 0。 */
export function formatToken(value: number | null | undefined): string {
  if (value == null) {
    return '—'
  }
  return String(value)
}
