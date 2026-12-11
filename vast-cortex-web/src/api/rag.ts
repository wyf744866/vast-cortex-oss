import http from '@/api/http'
import type {
  RagCorpusCreateBody,
  RagCorpusDetail,
  RagCorpusPatchBody,
  RagImportResponse,
  RagIndexStatus,
  RagParserExtensions,
  RagSearchRequest,
  RagSearchResponse,
} from '@/types/admin'

export function getRagAggregateStatus(): Promise<RagIndexStatus> {
  return http.get<RagIndexStatus>('/rag').then((r) => r.data)
}

/** @deprecated 使用 getRagAggregateStatus */
export function getRagStatus(): Promise<RagIndexStatus> {
  return getRagAggregateStatus()
}

export function listCorpora(): Promise<RagCorpusDetail[]> {
  return http.get<RagCorpusDetail[]>('/rag/corpora').then((r) => r.data)
}

export function getCorpus(key: string): Promise<RagCorpusDetail> {
  return http.get<RagCorpusDetail>(`/rag/corpora/${encodeURIComponent(key)}`).then((r) => r.data)
}

export function createCorpus(body: RagCorpusCreateBody): Promise<RagCorpusDetail> {
  return http.post<RagCorpusDetail>('/rag/corpora', body).then((r) => r.data)
}

export function patchCorpus(key: string, body: RagCorpusPatchBody): Promise<RagCorpusDetail> {
  return http
    .patch<RagCorpusDetail>(`/rag/corpora/${encodeURIComponent(key)}`, body)
    .then((r) => r.data)
}

export function deleteCorpus(key: string): Promise<void> {
  return http.delete(`/rag/corpora/${encodeURIComponent(key)}`).then(() => undefined)
}

export function importCorpusFile(key: string, file: File): Promise<RagImportResponse> {
  const form = new FormData()
  form.append('file', file)
  return http
    .post<RagImportResponse>(`/rag/corpora/${encodeURIComponent(key)}/import`, form, {
      headers: { 'Content-Type': 'multipart/form-data' },
    })
    .then((r) => r.data)
}

export function rebuildCorpus(key: string, force = false): Promise<void> {
  const params = force ? { force: 'true' } : undefined
  return http.post(`/rag/corpora/${encodeURIComponent(key)}/rebuild`, null, { params }).then(() => undefined)
}

export function searchRag(body: RagSearchRequest): Promise<RagSearchResponse> {
  return http.post<RagSearchResponse>('/rag/search', body).then((r) => r.data)
}

export function listParserExtensions(): Promise<RagParserExtensions> {
  return http.get<RagParserExtensions>('/rag/parsers').then((r) => r.data)
}
