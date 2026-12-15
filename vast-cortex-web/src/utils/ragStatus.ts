/** 语料库来源 → 中文展示 */
const CORPUS_ORIGIN_LABELS: Record<string, string> = {
  BUNDLED: '内置',
  MANAGED: '自建',
}

/** 切块策略 → 中文展示 */
const CHUNK_POLICY_LABELS: Record<string, string> = {
  GENERIC_TOKEN: '通用分块',
  MANUAL_PDF_STRUCTURE: '手册 PDF 结构',
  RULE_HEADING: '规则标题分块',
}

export function corpusOriginLabel(origin: string | null | undefined): string {
  if (origin == null || origin === '') {
    return '—'
  }
  const mapped = CORPUS_ORIGIN_LABELS[origin]
  if (mapped != null) {
    return mapped
  }
  return origin
}

export function chunkPolicyLabel(type: string | null | undefined): string {
  if (type == null || type === '') {
    return '—'
  }
  const mapped = CHUNK_POLICY_LABELS[type]
  if (mapped != null) {
    return mapped
  }
  return type
}

/** RAG 聚合/语料状态码 → 中文展示（API 仍返回英文码） */
const RAG_STATUS_LABELS: Record<string, string> = {
  READY: '就绪',
  BUILDING: '构建中',
  FAILED: '失败',
  DEGRADED: '降级',
  EMPTY: '空',
  IDLE: '空闲',
  UNKNOWN: '未知',
}

/** 试搜相关度展示小数位 */
const RAG_SEARCH_SCORE_FRACTION_DIGITS = 1

/** 试搜命中来源 → 中文展示 */
const RAG_SOURCE_LABELS: Record<string, string> = {
  NONE: '无命中',
  EXACT: '精确索引',
  VECTOR: '向量检索',
  MIXED: '混合',
}

export function ragStatusLabel(status: string | null | undefined): string {
  if (status == null || status === '') {
    return '—'
  }
  const mapped = RAG_STATUS_LABELS[status]
  if (mapped != null) {
    return mapped
  }
  return status
}

export function ragSourceLabel(source: string | null | undefined): string {
  if (source == null || source === '') {
    return '—'
  }
  const mapped = RAG_SOURCE_LABELS[source]
  if (mapped != null) {
    return mapped
  }
  return source
}

/** 试搜向量相关度（0~1）→ 百分比文案；精确索引或无分数时返回 null */
export function ragSearchScoreLabel(score: number | null | undefined, source?: string | null): string | null {
  if (source === 'EXACT') {
    return '精确匹配'
  }
  if (score == null || Number.isNaN(score)) {
    return null
  }
  const pct = ragSearchScorePercent(score)
  if (pct == null) {
    return null
  }
  return `相关度 ${pct.toFixed(RAG_SEARCH_SCORE_FRACTION_DIGITS)}%`
}

/** 试搜向量相关度（0~1）→ 百分比数值 */
export function ragSearchScorePercent(score: number | null | undefined): number | null {
  if (score == null || Number.isNaN(score)) {
    return null
  }
  return Math.max(0, Math.min(100, score * 100))
}

export type RagStatusTagType = 'default' | 'error' | 'info' | 'success' | 'warning'

/** MANAGED 语料文件台账状态 */
export const CORPUS_FILE_STATUSES = [
  'UPLOADED',
  'PARSING',
  'PARSED',
  'INDEXING',
  'INDEXED',
  'ERROR_PARSING',
  'ERROR_INDEXING',
] as const

export type CorpusFileStatus = (typeof CORPUS_FILE_STATUSES)[number]

const CORPUS_FILE_STATUS_LABELS: Record<string, string> = {
  UPLOADED: '已上传',
  PARSING: '解析中',
  PARSED: '已解析',
  INDEXING: '入库中',
  INDEXED: '已入库',
  ERROR_PARSING: '解析失败',
  ERROR_INDEXING: '入库失败',
}

export function corpusFileStatusLabel(status: string | null | undefined): string {
  if (status == null || status === '') {
    return '—'
  }
  const mapped = CORPUS_FILE_STATUS_LABELS[status]
  if (mapped != null) {
    return mapped
  }
  return status
}

export function corpusFileStatusTagType(status: string | null | undefined): RagStatusTagType {
  if (status === 'INDEXED') {
    return 'success'
  }
  if (status === 'PARSING' || status === 'INDEXING') {
    return 'info'
  }
  if (status === 'PARSED' || status === 'UPLOADED') {
    return 'warning'
  }
  if (status === 'ERROR_PARSING' || status === 'ERROR_INDEXING') {
    return 'error'
  }
  return 'default'
}

export function corpusHasProcessingDocuments(
  stats: { byStatus?: Record<string, number> } | null | undefined,
): boolean {
  if (stats == null || stats.byStatus == null) {
    return false
  }
  const by = stats.byStatus
  return (by.PARSING ?? 0) > 0 || (by.INDEXING ?? 0) > 0
}

export function ragStatusTagType(status: string | null | undefined): RagStatusTagType {
  if (status === 'READY') {
    return 'success'
  }
  if (status === 'BUILDING') {
    return 'info'
  }
  if (status === 'FAILED') {
    return 'error'
  }
  if (status === 'DEGRADED') {
    return 'warning'
  }
  if (status === 'EMPTY') {
    return 'default'
  }
  return 'default'
}
