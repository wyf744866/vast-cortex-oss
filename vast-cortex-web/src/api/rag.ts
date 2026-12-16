import http from '@/api/http'
import type {
  RagChunkPreset,
  RagCorpusCreateBody,
  RagCorpusDetail,
  RagCorpusDocumentActionResult,
  RagCorpusDocumentPage,
  RagCorpusPatchBody,
  RagImportResponse,
  RagIndexStatus,
  RagParserExtensions,
  RagSearchRequest,
  RagSearchResponse,
} from '@/types/admin'

export interface ListCorpusDocumentsQuery {
  status?: string
  keyword?: string
  page?: number
  pageSize?: number
}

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

export function listChunkPresets(): Promise<RagChunkPreset[]> {
  return http.get<RagChunkPreset[]>('/rag/chunk-presets').then((r) => r.data)
}

function corpusDocumentsPath(key: string, suffix = ''): string {
  const base = `/rag/corpora/${encodeURIComponent(key)}/documents`
  return suffix === '' ? base : `${base}${suffix}`
}

export function listCorpusDocuments(
  key: string,
  query: ListCorpusDocumentsQuery = {},
): Promise<RagCorpusDocumentPage> {
  return http
    .get<RagCorpusDocumentPage>(corpusDocumentsPath(key), { params: query })
    .then((r) => r.data)
}

export function parseCorpusDocuments(
  key: string,
  ids: string[],
): Promise<RagCorpusDocumentActionResult> {
  return http
    .post<RagCorpusDocumentActionResult>(corpusDocumentsPath(key, '/parse'), { ids })
    .then((r) => r.data)
}

export function parsePendingCorpusDocuments(key: string): Promise<RagCorpusDocumentActionResult> {
  return http
    .post<RagCorpusDocumentActionResult>(corpusDocumentsPath(key, '/parse-pending'))
    .then((r) => r.data)
}

export function indexCorpusDocuments(
  key: string,
  ids: string[],
): Promise<RagCorpusDocumentActionResult> {
  return http
    .post<RagCorpusDocumentActionResult>(corpusDocumentsPath(key, '/index'), { ids })
    .then((r) => r.data)
}

export function indexPendingCorpusDocuments(key: string): Promise<RagCorpusDocumentActionResult> {
  return http
    .post<RagCorpusDocumentActionResult>(corpusDocumentsPath(key, '/index-pending'))
    .then((r) => r.data)
}

export function reindexAllCorpusDocuments(key: string): Promise<RagCorpusDocumentActionResult> {
  return http
    .post<RagCorpusDocumentActionResult>(corpusDocumentsPath(key, '/reindex-all'))
    .then((r) => r.data)
}

export function reparseCorpusDocument(key: string, id: string): Promise<RagCorpusDocumentActionResult> {
  return http
    .post<RagCorpusDocumentActionResult>(corpusDocumentsPath(key, `/${encodeURIComponent(id)}/reparse`))
    .then((r) => r.data)
}

export function deleteCorpusDocument(key: string, id: string): Promise<void> {
  return http.delete(corpusDocumentsPath(key, `/${encodeURIComponent(id)}`)).then(() => undefined)
}
