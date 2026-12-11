import http from '@/api/http'
import type { ProjectMatrixRow } from '@/api/projects'

export interface ApiKeyItem {
  id: string
  name: string
  keyPrefix: string
  createdAt: string
  plainKey?: string
  /** 详情接口返回：业务面 Base（含 server.port） */
  apiBaseUrl?: string
  /** 详情接口返回：该项目关联资源摘要（矩阵单行） */
  resources?: ProjectMatrixRow
}

export async function listApiKeys(): Promise<ApiKeyItem[]> {
  const { data } = await http.get<ApiKeyItem[]>('/api-keys')
  return data
}

export async function createApiKey(name: string): Promise<ApiKeyItem> {
  const { data } = await http.post<ApiKeyItem>('/api-keys', { name })
  return data
}

export async function getApiKey(id: string): Promise<ApiKeyItem> {
  const { data } = await http.get<ApiKeyItem>(`/api-keys/${encodeURIComponent(id)}`)
  return data
}

export async function deleteApiKey(id: string): Promise<void> {
  await http.delete(`/api-keys/${encodeURIComponent(id)}`)
}
