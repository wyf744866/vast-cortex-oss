import type { AgentKnowledges, AgentRemoteKnowledgeBinding } from '@/api/agentDefinitions'
import type { RetrievalConfigWriteBody } from '@/api/remoteKnowledge'
import { REMOTE_KNOWLEDGE_EXTRA_VECTOR_WEIGHT_KEY } from '@/constants/remoteKnowledge'

export const KNOWLEDGES_LOCAL_MAX_ITEMS = 32

export interface RemoteBindingRetrievalForm {
  topK: number | null
  similarityThreshold: number | null
  resultMaxChars: number | null
  vectorWeight: number | null
}

export interface RemoteBindingEditorState {
  connectionId: string
  datasets: Array<{ id: string; name: string }>
  retrieval: RemoteBindingRetrievalForm
  datasetKeyword: string
  datasetListItems: Array<{ label: string; value: string }>
  datasetNameCache: Record<string, string>
  datasetTotal: number
  datasetPage: number
  datasetLoading: boolean
  datasetLoadComplete: boolean
}

export function emptyRemoteBindingEditor(): RemoteBindingEditorState {
  return {
    connectionId: '',
    datasets: [],
    retrieval: {
      topK: null,
      similarityThreshold: null,
      resultMaxChars: null,
      vectorWeight: null,
    },
    datasetKeyword: '',
    datasetListItems: [],
    datasetNameCache: {},
    datasetTotal: 0,
    datasetPage: 0,
    datasetLoading: false,
    datasetLoadComplete: false,
  }
}

/** 省略 / null 归一为空对象 */
export function normalizeKnowledgesRead(
  raw: AgentKnowledges | null | undefined,
): AgentKnowledges {
  if (raw == null) {
    return { local: [], remote: [] }
  }
  const local = Array.isArray(raw.local) ? [...raw.local] : []
  const remote = Array.isArray(raw.remote)
    ? raw.remote.map((binding) => ({
        connectionId: binding.connectionId ?? '',
        datasets: Array.isArray(binding.datasets)
          ? binding.datasets.map((d) => ({
              id: d.id,
              name: d.name ?? d.id,
            }))
          : [],
        retrievalConfig: binding.retrievalConfig,
      }))
    : []
  return { local, remote }
}

function readRetrievalForm(
  config: AgentRemoteKnowledgeBinding['retrievalConfig'],
): RemoteBindingRetrievalForm {
  const form: RemoteBindingRetrievalForm = {
    topK: null,
    similarityThreshold: null,
    resultMaxChars: null,
    vectorWeight: null,
  }
  if (config == null) {
    return form
  }
  if (config.topK !== undefined && config.topK !== null) {
    form.topK = config.topK
  }
  if (config.similarityThreshold !== undefined && config.similarityThreshold !== null) {
    form.similarityThreshold = config.similarityThreshold
  }
  if (config.resultMaxChars !== undefined && config.resultMaxChars !== null) {
    form.resultMaxChars = config.resultMaxChars
  }
  const extra = config.extra
  if (extra != null) {
    const weight = extra[REMOTE_KNOWLEDGE_EXTRA_VECTOR_WEIGHT_KEY]
    if (typeof weight === 'number') {
      form.vectorWeight = weight
    }
  }
  return form
}

export function remoteBindingsFromKnowledges(knowledges: AgentKnowledges): RemoteBindingEditorState[] {
  const editors: RemoteBindingEditorState[] = []
  for (const binding of knowledges.remote) {
    if (binding.connectionId.trim() === '') {
      continue
    }
    const editor = emptyRemoteBindingEditor()
    editor.connectionId = binding.connectionId
    editor.datasets = binding.datasets.map((d) => ({
      id: d.id,
      name: d.name.trim() !== '' ? d.name : d.id,
    }))
    editor.datasetNameCache = {}
    editor.retrieval = readRetrievalForm(binding.retrievalConfig)
    editors.push(editor)
  }
  return editors
}

export function buildRetrievalConfigBody(
  retrieval: RemoteBindingRetrievalForm,
): RetrievalConfigWriteBody | undefined {
  const extra: Record<string, number> = {}
  if (retrieval.vectorWeight !== null) {
    extra[REMOTE_KNOWLEDGE_EXTRA_VECTOR_WEIGHT_KEY] = retrieval.vectorWeight
  }
  const hasExtra = Object.keys(extra).length > 0
  if (
    retrieval.topK === null &&
    retrieval.similarityThreshold === null &&
    retrieval.resultMaxChars === null &&
    !hasExtra
  ) {
    return undefined
  }
  return {
    topK: retrieval.topK,
    similarityThreshold: retrieval.similarityThreshold,
    resultMaxChars: retrieval.resultMaxChars,
    extra: hasExtra ? extra : undefined,
  }
}

export function buildKnowledgesFromForm(
  localKeys: string[],
  remoteEditors: RemoteBindingEditorState[],
): AgentKnowledges {
  const local = [...localKeys]
  const remote: AgentRemoteKnowledgeBinding[] = []
  for (const editor of remoteEditors) {
    const connectionId = editor.connectionId.trim()
    if (connectionId === '' || editor.datasets.length === 0) {
      continue
    }
    const binding: AgentRemoteKnowledgeBinding = {
      connectionId,
      datasets: editor.datasets.map((d) => ({
        id: d.id,
        name: d.name.trim() !== '' ? d.name : d.id,
      })),
    }
    const retrievalConfig = buildRetrievalConfigBody(editor.retrieval)
    if (retrievalConfig !== undefined) {
      binding.retrievalConfig = retrievalConfig
    }
    remote.push(binding)
  }
  return { local, remote }
}