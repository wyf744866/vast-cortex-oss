import http from '@/api/http'

export interface RemoteMcpItem {
  id: string
  name: string
  description?: string
  url: string
  transport: string
  timeout: number
  headers?: string
  apiKey?: string
  enabled: boolean
  probeStatus?: string | null
  probeMessage?: string | null
  probeSummary?: string | null
  summaryStatus?: string | null
  lastProbeAt?: string | null
  lastOkAt?: string | null
  /** 项目关联（空 = 全项目下发） */
  projects?: string[]
}

export interface RemoteMcpWriteBody {
  name: string
  description?: string
  endpoint: string
  protocol?: string
  status?: string
  timeout?: number
  headers?: string
  apiKey?: string
}

export function listRemoteMcp(): Promise<RemoteMcpItem[]> {
  return http.get<RemoteMcpItem[]>('/remote-mcp').then((r) => r.data)
}

export function getRemoteMcp(id: string): Promise<RemoteMcpItem> {
  return http.get<RemoteMcpItem>(`/remote-mcp/${encodeURIComponent(id)}`).then((r) => r.data)
}

export function createRemoteMcp(body: RemoteMcpWriteBody): Promise<RemoteMcpItem> {
  return http.post<RemoteMcpItem>('/remote-mcp', body).then((r) => r.data)
}

export function updateRemoteMcp(id: string, body: RemoteMcpWriteBody): Promise<RemoteMcpItem> {
  return http.put<RemoteMcpItem>(`/remote-mcp/${encodeURIComponent(id)}`, body).then((r) => r.data)
}

export function deleteRemoteMcp(id: string): Promise<void> {
  return http.delete(`/remote-mcp/${encodeURIComponent(id)}`).then(() => undefined)
}

/** 异步触发探活，HTTP 202，不阻塞等待上游 */
export function refreshRemoteMcpProbe(id: string): Promise<void> {
  return http.post(`/remote-mcp/${encodeURIComponent(id)}/probe`).then(() => undefined)
}

/** 覆盖式写入项目关联；空数组即清空（全项目可见）。变更会影响 runtime 下发。 */
export function saveRemoteMcpProjects(id: string, projects: string[]): Promise<RemoteMcpItem> {
  return http
    .put<RemoteMcpItem>(`/remote-mcp/${encodeURIComponent(id)}/projects`, { projects })
    .then((r) => r.data)
}
