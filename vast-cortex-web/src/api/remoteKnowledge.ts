import http from '@/api/http'

/** 试搜 / Agent 绑定写入体：扁平；缺省字段 / null = 使用默认 */
export interface RetrievalConfigWriteBody {
  topK?: number | null
  similarityThreshold?: number | null
  resultMaxChars?: number | null
  /** 类型专属扩展，RAGFlow: vectorSimilarityWeight */
  extra?: Record<string, number>
}

export interface RemoteKnowledgeItem {
  id: string
  name: string
  type: string
  baseUrl: string
  apiKey: string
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

export interface RemoteKnowledgeWriteBody {
  name: string
  type?: string
  baseUrl: string
  apiKey?: string
  enabled?: boolean
}

export interface RemoteDatasetItem {
  id: string
  name: string
  description?: string | null
  documentCount?: number | null
  chunkCount?: number | null
}

export interface RemoteDatasetPage {
  items: RemoteDatasetItem[]
  total: number
}

export interface RemoteDatasetQuery {
  page: number
  pageSize: number
  keyword?: string
}

export interface RemoteSearchHit {
  content: string
  documentName?: string | null
  datasetId?: string | null
  score?: number | null
}

export interface RemoteSearchResult {
  hits: RemoteSearchHit[]
  empty: boolean
}

export interface RemoteSearchBody {
  query: string
  datasetIds: string[]
  /** 可选；省略或字段空则用代码缺省 */
  retrievalConfig?: RetrievalConfigWriteBody
}

export function listRemoteKnowledge(): Promise<RemoteKnowledgeItem[]> {
  return http.get<RemoteKnowledgeItem[]>('/remote-knowledge').then((r) => r.data)
}

export function getRemoteKnowledge(id: string): Promise<RemoteKnowledgeItem> {
  return http.get<RemoteKnowledgeItem>(`/remote-knowledge/${encodeURIComponent(id)}`).then((r) => r.data)
}

export function createRemoteKnowledge(body: RemoteKnowledgeWriteBody): Promise<RemoteKnowledgeItem> {
  return http.post<RemoteKnowledgeItem>('/remote-knowledge', body).then((r) => r.data)
}

export function updateRemoteKnowledge(id: string, body: RemoteKnowledgeWriteBody): Promise<RemoteKnowledgeItem> {
  return http.put<RemoteKnowledgeItem>(`/remote-knowledge/${encodeURIComponent(id)}`, body).then((r) => r.data)
}

export function deleteRemoteKnowledge(id: string): Promise<void> {
  return http.delete(`/remote-knowledge/${encodeURIComponent(id)}`).then(() => undefined)
}

/** 异步触发探活，HTTP 202，不阻塞等待上游 */
export function refreshRemoteKnowledgeProbe(id: string): Promise<void> {
  return http
    .post(`/remote-knowledge/${encodeURIComponent(id)}/probe`)
    .then(() => undefined)
}

/** 覆盖式写入项目关联；空数组即清空（全项目可见）。变更会影响 runtime 下发。 */
export function saveRemoteKnowledgeProjects(id: string, projects: string[]): Promise<RemoteKnowledgeItem> {
  return http
    .put<RemoteKnowledgeItem>(`/remote-knowledge/${encodeURIComponent(id)}/projects`, { projects })
    .then((r) => r.data)
}

/** 分页列出上游数据集（管理面，JWT）；pageSize 上限 100 */
export function listRemoteDatasets(id: string, query: RemoteDatasetQuery): Promise<RemoteDatasetPage> {
  const params: Record<string, string | number> = {
    page: query.page,
    pageSize: query.pageSize,
  }
  const keyword = query.keyword === undefined ? '' : query.keyword.trim()
  if (keyword !== '') {
    params.keyword = keyword
  }
  return http
    .get<RemoteDatasetPage>(`/remote-knowledge/${encodeURIComponent(id)}/datasets`, { params })
    .then((r) => r.data)
}

/** 试搜：在所选数据集上检索，最多 16 个数据集；结果已由服务端按 resultMaxChars 截断 */
export function trialSearchRemote(id: string, body: RemoteSearchBody): Promise<RemoteSearchResult> {
  return http
    .post<RemoteSearchResult>(`/remote-knowledge/${encodeURIComponent(id)}/search`, body)
    .then((r) => r.data)
}
