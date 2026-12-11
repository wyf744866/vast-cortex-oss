import http from '@/api/http'

export interface SystemModelAssignment {
  alias: string
  kind: 'chat' | 'embedding' | 'rerank' | 'ocr'
  requiresVision: boolean
  description?: string | null
  reserved: boolean
  modelId?: string | null
  fallbacks: string[]
}

export interface SystemModelAssignBody {
  kind?: string
  requiresVision?: boolean
  description?: string
  modelId?: string | null
  fallbacks?: string[]
}

export function listSystemModels(): Promise<SystemModelAssignment[]> {
  return http.get<SystemModelAssignment[]>('/system-models').then((r) => r.data)
}

export function assignSystemModel(
  alias: string,
  body: SystemModelAssignBody,
): Promise<SystemModelAssignment> {
  return http
    .put<SystemModelAssignment>(`/system-models/${encodeURIComponent(alias)}`, body)
    .then((r) => r.data)
}

/** 新建自定义对话别名；别名已存在时后端返回 409 */
export function createSystemModel(
  alias: string,
  body: SystemModelAssignBody,
): Promise<SystemModelAssignment> {
  return http
    .post<SystemModelAssignment>(`/system-models/${encodeURIComponent(alias)}`, body)
    .then((r) => r.data)
}

export function removeSystemModel(alias: string): Promise<void> {
  return http.delete(`/system-models/${encodeURIComponent(alias)}`).then(() => undefined)
}
