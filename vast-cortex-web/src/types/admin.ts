/** 对齐 LlmModelResponse */
export interface LlmModel {
  id: string
  name: string
  modelType: string
  baseUrl: string
  pathStyle: string
  ocrStyle?: string
  multipartField?: string
  apiKey: string
  model: string
  temperature?: number | null
  dimensions?: number | null
  contextWindowTokens?: number | null
  providerId?: string
  vision?: boolean
  enabled?: boolean
  probeStatus?: string | null
  probeMessage?: string | null
  lastProbeAt?: string | null
  lastOkAt?: string | null
}

/** 对齐 ModelCreateRequest；连接在供应商上，目录可覆盖 apiKey */
export interface ModelCreateBody {
  id?: string
  name: string
  modelType: string
  providerId: string
  pathStyle?: string
  ocrStyle?: string
  multipartField?: string
  apiKey?: string
  model: string
  temperature?: number
  dimensions?: number
  contextWindowTokens?: number
  vision?: boolean
  enabled?: boolean
}

/** 对齐 ModelUpdateRequest；地址以供应商为准，密钥可覆盖或 clearApiKeyOverride 回落 */
export interface ModelUpdateBody {
  name?: string
  modelType?: string
  providerId?: string
  pathStyle?: string
  ocrStyle?: string
  multipartField?: string
  apiKey?: string
  clearApiKeyOverride?: boolean
  model?: string
  temperature?: number
  dimensions?: number
  /** 传 0 清除元数据 */
  contextWindowTokens?: number
  vision?: boolean
  enabled?: boolean
}

/** 对齐 SkillViewResponse */
export interface SkillView {
  name: string
  description: string
  source: string
  enabled: boolean
  metadata?: Record<string, unknown>
}

/** 对齐 SkillDetailResponse */
export interface SkillDetail extends SkillView {
  skillMarkdown: string
  resources: Record<string, string>
}

/** 对齐 RagCorpusIndexResponse（嵌套于 RagCorpusDetail.index） */
export interface RagCorpusIndex {
  status: string
  corpusHashSummary?: string
  embedModelId?: string
  embedModelName?: string
  embedDimensions?: number | null
  message?: string
  updatedAtEpochMs: number
}

/** D10：对齐 RagIndexStatusResponse（仅 status） */
export interface RagIndexStatus {
  status: string
}

/** 对齐 RagCorpusDetailResponse */
export interface RagCorpusDetail {
  key: string
  displayName: string
  description: string
  origin: string
  directoryName: string
  filterKeys: string[]
  chunkPolicyType: string
  chunkPolicyParams: string
  topK: number
  enabled: boolean
  indexStale: boolean
  documentCount: number
  index?: RagCorpusIndex | null
  exactIndexError?: string
}

/** 对齐 RagCorpusCreateRequest */
export interface RagCorpusCreateBody {
  key: string
  displayName: string
  description?: string
  topK?: number
}

/** 对齐 RagCorpusPatchRequest */
export interface RagCorpusPatchBody {
  displayName?: string
  description?: string
  enabled?: boolean
}

/** 对齐 RagSearchRequest */
export interface RagSearchRequest {
  corpus: string
  query: string
  topK?: number
  filters?: Record<string, string>
}

/** 试搜单条命中 */
export interface RagSearchHit {
  content: string
  score: number | null
  source: string
}

/** 对齐 RagSearchResponse */
export interface RagSearchResponse {
  hitCount: number
  source: string
  content: string
  hits: RagSearchHit[]
  corpusAvailable: boolean
}

/** 对齐 RagCorpusImportResponse */
export interface RagImportResponse {
  imported: string[]
  skipped: string[]
}

/** 对齐 GET /rag/parsers */
export interface RagParserExtensions {
  extensions: string[]
}
