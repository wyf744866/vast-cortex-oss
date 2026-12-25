import http, { businessHttp } from '@/api/http'
import type { RetrievalConfigWriteBody } from '@/api/remoteKnowledge'

export interface AgentRemoteDatasetRef {
  id: string
  name: string
}

/** 与后端 RemoteRetrievalConfig 写入体一致；省略 / 全空 = 代码缺省 */
export type AgentKnowledgesRetrievalConfig = RetrievalConfigWriteBody

export interface AgentRemoteKnowledgeBinding {
  connectionId: string
  datasets: AgentRemoteDatasetRef[]
  retrievalConfig?: AgentKnowledgesRetrievalConfig | null
}

export interface AgentKnowledges {
  local: string[]
  remote: AgentRemoteKnowledgeBinding[]
}

/** 编排上下文压缩；省略字段后端按 AgentScope 现网默认补齐 */
export interface AgentCompactionConfig {
  enabled?: boolean
  triggerTokens?: number
  triggerMessages?: number
  keepMessages?: number
}

/** 大工具结果落盘；省略字段后端按 AgentScope 现网默认补齐 */
export interface AgentToolResultEvictionConfig {
  enabled?: boolean
  maxResultChars?: number
}

/** 运行限额与上下文策略；省略 / null 时后端填充 defaults */
export interface AgentRuntimeConfig {
  maxIters?: number
  /** 模型失败后的额外重试次数（建壳映射为 maxRetries = count + 1） */
  modelRetryCount?: number
  compaction?: AgentCompactionConfig | null
  toolResultEviction?: AgentToolResultEvictionConfig | null
}

export type AgentSandboxMode = 'LOCAL' | 'DOCKER'
export type AgentSandboxIsolationScope = 'USER' | 'SESSION'

/** 编排沙盒；省略 / null 时后端按 LOCAL / 空镜像 / USER 补齐 */
export interface AgentSandboxConfig {
  mode?: AgentSandboxMode
  image?: string
  isolationScope?: AgentSandboxIsolationScope
}

export interface AgentSandboxImageStatus {
  image: string
  ready: boolean
}

export interface AgentSandboxStatus {
  enabled: boolean
  requireSandboxForShell: boolean
  backend: string
  dockerReachable: boolean
  defaultImage: string
  defaultImageReady: boolean
  allowedImages: AgentSandboxImageStatus[]
  memoryLimit: string
  cpuCount: number
  pidsLimit: number
  network: string
  workspaceRoot: string
}

/** 管理面 Agent 配置。字段名与库存 JSON 一致。 */
export interface AgentDefinitionConfig {
  systemPrompt?: string
  modelId?: string
  /** true 表示包含当前及以后新增的 Skill；省略视为 true */
  allSkills?: boolean
  /** allSkills 为 false 时的显式名单；空数组表示一个都不选 */
  skills?: string[]
  /** 远程 MCP 登记 name；省略或空数组表示不挂 MCP */
  mcps?: string[]
  /** 内置工具勾选（不含 execute）；省略时后端收成只读缺省 */
  builtins?: string[]
  /** 是否启用 shell 能力；省略视为 false */
  shell?: boolean
  /** 编排可用的知识范围；省略 / null 读写均视为空 */
  knowledges?: AgentKnowledges | null
  /** 运行限额与上下文策略；省略 / null 时后端填充 defaults */
  runtime?: AgentRuntimeConfig | null
  /** 沙盒隔离；省略时后端按 LOCAL 补齐 */
  sandbox?: AgentSandboxConfig | null
}

/** 对齐 AgentDefinitionResponse（管理面完整 / 选择器摘要） */
export interface AgentDefinitionItem {
  agentId: string
  name: string
  description?: string
  enabled: boolean
  /** 选择器摘要上的只读 MCP name */
  mcps?: string[]
  /** 选择器摘要上的只读沙盒模式；缺省 LOCAL */
  sandboxMode?: AgentSandboxMode | string
  config?: AgentDefinitionConfig
  createdBy?: string
  updatedBy?: string
  createdAt?: number
  updatedAt?: number
}

export interface AgentDefinitionCreateBody {
  agentId: string
  name: string
  description?: string
  enabled?: boolean
  config?: AgentDefinitionConfig
}

export interface AgentDefinitionUpdateBody {
  name?: string
  description?: string
  enabled?: boolean
  config?: AgentDefinitionConfig
}

/** 管理面：含禁用 */
export function listAgentDefinitions(): Promise<AgentDefinitionItem[]> {
  return http.get<AgentDefinitionItem[]>('/agents').then((r) => r.data)
}

export function getAgentDefinition(agentId: string): Promise<AgentDefinitionItem> {
  return http
    .get<AgentDefinitionItem>(`/agents/${encodeURIComponent(agentId)}`)
    .then((r) => r.data)
}

export function createAgentDefinition(
  body: AgentDefinitionCreateBody,
): Promise<AgentDefinitionItem> {
  return http.post<AgentDefinitionItem>('/agents', body).then((r) => r.data)
}

export function updateAgentDefinition(
  agentId: string,
  body: AgentDefinitionUpdateBody,
): Promise<AgentDefinitionItem> {
  return http
    .put<AgentDefinitionItem>(`/agents/${encodeURIComponent(agentId)}`, body)
    .then((r) => r.data)
}

export function deleteAgentDefinition(agentId: string): Promise<void> {
  return http.delete(`/agents/${encodeURIComponent(agentId)}`).then(() => undefined)
}

/** 对话页选择器：仅 enabled 摘要（业务面前缀 /api/v1） */
export function listEnabledAgentDefinitions(): Promise<AgentDefinitionItem[]> {
  return businessHttp
    .get<AgentDefinitionItem[]>('/agent/definitions')
    .then((r) => r.data)
}

/** 站点 Docker 沙盒只读状态（管理面前缀 /api/v1/admin） */
export function getAgentSandboxStatus(): Promise<AgentSandboxStatus> {
  return http.get<AgentSandboxStatus>('/agent/sandbox/status').then((r) => r.data)
}
