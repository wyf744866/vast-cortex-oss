import http from '@/api/http'

/** T1 固定返回空列表 */
export function listMemory(): Promise<unknown[]> {
  return http.get<unknown[]>('/memory').then((r) => r.data)
}
