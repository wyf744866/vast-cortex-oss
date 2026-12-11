import http from '@/api/http'

export interface EvaluationItem {
  id: string
  name: string
  type: string
  baseUrl: string
  publicKey?: string
  secretKey?: string
  enabled: boolean
  projects: string[]
  probeStatus?: string | null
  probeMessage?: string | null
  probeSummary?: string | null
  summaryStatus?: string | null
  lastProbeAt?: string | null
  lastOkAt?: string | null
}

export interface EvaluationWriteBody {
  name: string
  type: string
  baseUrl: string
  publicKey?: string
  secretKey?: string
  enabled?: boolean
  projects?: string[]
}

export function listEvaluation(): Promise<EvaluationItem[]> {
  return http.get<EvaluationItem[]>('/evaluation').then((r) => r.data)
}

export function getEvaluation(id: string): Promise<EvaluationItem> {
  return http.get<EvaluationItem>(`/evaluation/${encodeURIComponent(id)}`).then((r) => r.data)
}

export function createEvaluation(body: EvaluationWriteBody): Promise<EvaluationItem> {
  return http.post<EvaluationItem>('/evaluation', body).then((r) => r.data)
}

export function updateEvaluation(id: string, body: EvaluationWriteBody): Promise<EvaluationItem> {
  return http.put<EvaluationItem>(`/evaluation/${encodeURIComponent(id)}`, body).then((r) => r.data)
}

export function deleteEvaluation(id: string): Promise<void> {
  return http.delete(`/evaluation/${encodeURIComponent(id)}`).then(() => undefined)
}

/** 异步触发探活，HTTP 202，不阻塞等待上游 */
export function refreshEvaluationProbe(id: string): Promise<void> {
  return http.post(`/evaluation/${encodeURIComponent(id)}/probe`).then(() => undefined)
}
