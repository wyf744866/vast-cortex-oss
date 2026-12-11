import http from '@/api/http'

export interface LlmProviderItem {
  id: string
  name: string
  baseUrl: string
  apiKey?: string
  /** 内置模板标识；自定义为 null/undefined */
  templateId?: string | null
  /** 静态出站 HTTP 头；敏感键值为 **** */
  headers?: Record<string, string> | null
}

export type LlmProviderWriteBody = {
  name: string
  baseUrl: string
  apiKey?: string
  headers?: Record<string, string>
}

export function listProviders(): Promise<LlmProviderItem[]> {
  return http.get<LlmProviderItem[]>('/providers').then((r) => r.data)
}

export function createProvider(body: LlmProviderWriteBody): Promise<LlmProviderItem> {
  return http.post<LlmProviderItem>('/providers', body).then((r) => r.data)
}

export function updateProvider(id: string, body: LlmProviderWriteBody): Promise<LlmProviderItem> {
  return http.put<LlmProviderItem>(`/providers/${encodeURIComponent(id)}`, body).then((r) => r.data)
}

export function deleteProvider(id: string): Promise<void> {
  return http.delete(`/providers/${encodeURIComponent(id)}`).then(() => undefined)
}
