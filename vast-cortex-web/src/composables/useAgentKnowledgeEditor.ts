import type { AgentKnowledges } from '@/api/agentDefinitions'
import { listCorpora } from '@/api/rag'
import {
  listRemoteDatasets,
  listRemoteKnowledge,
  type RemoteKnowledgeItem,
} from '@/api/remoteKnowledge'
import {
  REMOTE_KNOWLEDGE_DATASET_PAGE_SIZE,
  REMOTE_KNOWLEDGE_DATASET_SCROLL_BOTTOM_GAP_PX,
  REMOTE_KNOWLEDGE_DATASET_SEARCH_DEBOUNCE_MS,
} from '@/constants/remoteKnowledge'
import type { RagCorpusDetail } from '@/types/admin'
import {
  buildKnowledgesFromForm,
  emptyRemoteBindingEditor,
  KNOWLEDGES_LOCAL_MAX_ITEMS,
  normalizeKnowledgesRead,
  remoteBindingsFromKnowledges,
  type RemoteBindingEditorState,
} from '@/utils/agentKnowledgesConfig'
import { useMessage } from 'naive-ui'
import { computed, ref } from 'vue'

export function useAgentKnowledgeEditor() {
  const message = useMessage()

  const corpora = ref<RagCorpusDetail[]>([])
  const remoteConnections = ref<RemoteKnowledgeItem[]>([])
  const formLocalKeys = ref<string[]>([])
  const remoteBindings = ref<RemoteBindingEditorState[]>([])
  const corpusFilter = ref('')

  const datasetSearchTimers = new Map<number, ReturnType<typeof setTimeout>>()
  const datasetRequestSeqByIndex = new Map<number, number>()

  const enabledCorpora = computed(() => {
  const list: RagCorpusDetail[] = []
  for (const c of corpora.value) {
    if (c.enabled) {
      list.push(c)
    }
  }
  return list
  })

  const filteredCorpora = computed(() => {
    const keyword = corpusFilter.value.trim().toLowerCase()
    if (keyword === '') {
      return enabledCorpora.value
    }
    const list: RagCorpusDetail[] = []
    for (const c of enabledCorpora.value) {
      const key = c.key.toLowerCase()
      const name = c.displayName.toLowerCase()
      if (key.includes(keyword) || name.includes(keyword)) {
        list.push(c)
      }
    }
    return list
  })

  const localSelectionSummary = computed(
    () => `已选 ${formLocalKeys.value.length} / ${enabledCorpora.value.length} 个本地语料库`,
  )

  const enabledRemoteConnections = computed(() =>
    remoteConnections.value.filter((item) => item.enabled),
  )

  async function loadCatalog(): Promise<void> {
    const [corpusRows, remoteRows] = await Promise.all([
      listCorpora(),
      listRemoteKnowledge().catch(() => [] as RemoteKnowledgeItem[]),
    ])
    corpora.value = corpusRows
    remoteConnections.value = remoteRows
  }

  function resetKnowledgeForm(): void {
    formLocalKeys.value = []
    remoteBindings.value = []
    corpusFilter.value = ''
  }

  function applyKnowledges(raw: AgentKnowledges | null | undefined): void {
    const knowledges = normalizeKnowledgesRead(raw)
    formLocalKeys.value = [...knowledges.local]
    remoteBindings.value = remoteBindingsFromKnowledges(knowledges)
  }

  function buildKnowledges(): AgentKnowledges {
    return buildKnowledgesFromForm(formLocalKeys.value, remoteBindings.value)
  }

  function isLocalSelected(key: string): boolean {
    return formLocalKeys.value.includes(key)
  }

  function toggleLocal(key: string): void {
    if (formLocalKeys.value.includes(key)) {
      formLocalKeys.value = formLocalKeys.value.filter((k) => k !== key)
      return
    }
    if (formLocalKeys.value.length >= KNOWLEDGES_LOCAL_MAX_ITEMS) {
      message.warning(`最多选择 ${KNOWLEDGES_LOCAL_MAX_ITEMS} 个本地语料库`)
      return
    }
    formLocalKeys.value = [...formLocalKeys.value, key]
  }

  function clearLocal(): void {
    formLocalKeys.value = []
  }

  function addRemoteBinding(): void {
    remoteBindings.value = [...remoteBindings.value, emptyRemoteBindingEditor()]
  }

  function removeRemoteBinding(index: number): void {
    const next = [...remoteBindings.value]
    next.splice(index, 1)
    remoteBindings.value = next
    datasetSearchTimers.delete(index)
    datasetRequestSeqByIndex.delete(index)
  }

  function onRemoteConnectionChange(index: number, connectionId: string): void {
    const next = [...remoteBindings.value]
    const editor = { ...emptyRemoteBindingEditor(), connectionId }
    next[index] = editor
    remoteBindings.value = next
    if (connectionId.trim() !== '') {
      void loadDatasetsForBinding(index, true)
    }
  }

  function datasetIdsForBinding(binding: RemoteBindingEditorState): string[] {
    return binding.datasets.map((d) => d.id)
  }

  function staleDatasetIds(binding: RemoteBindingEditorState): Set<string> {
    if (!binding.datasetLoadComplete || binding.connectionId.trim() === '') {
      return new Set()
    }
    const stale = new Set<string>()
    for (const d of binding.datasets) {
      if (binding.datasetNameCache[d.id] === undefined) {
        stale.add(d.id)
      }
    }
    return stale
  }

  function datasetDisplayName(binding: RemoteBindingEditorState, id: string): string {
    const live = binding.datasetNameCache[id]
    if (live !== undefined) {
      return live
    }
    const snap = binding.datasets.find((d) => d.id === id)
    return snap?.name ?? id
  }

  function datasetOptionsForBinding(binding: RemoteBindingEditorState): Array<{ label: string; value: string }> {
    const options = [...binding.datasetListItems]
    const present = new Set<string>()
    for (const option of options) {
      present.add(option.value)
    }
    const stale = staleDatasetIds(binding)
    for (const d of binding.datasets) {
      if (!present.has(d.id)) {
        const suffix = stale.has(d.id) ? '（已失效）' : ''
        options.push({ label: `${datasetDisplayName(binding, d.id)}${suffix}`, value: d.id })
      }
    }
    return options
  }

  async function loadDatasetsForBinding(index: number, reset: boolean): Promise<void> {
    const binding = remoteBindings.value[index]
    if (binding === undefined || binding.connectionId.trim() === '') {
      return
    }
    const nextPage = reset ? 1 : binding.datasetPage + 1
    const prevSeq = datasetRequestSeqByIndex.get(index) ?? 0
    const seq = prevSeq + 1
    datasetRequestSeqByIndex.set(index, seq)

    const next = [...remoteBindings.value]
    next[index] = { ...binding, datasetLoading: true }
    remoteBindings.value = next

    try {
      const page = await listRemoteDatasets(binding.connectionId, {
        page: nextPage,
        pageSize: REMOTE_KNOWLEDGE_DATASET_PAGE_SIZE,
        keyword: binding.datasetKeyword,
      })
      if (datasetRequestSeqByIndex.get(index) !== seq) {
        return
      }
      const current = remoteBindings.value[index]
      if (current === undefined) {
        return
      }
      const loaded: Array<{ label: string; value: string }> = reset
        ? []
        : [...current.datasetListItems]
      const cache = { ...current.datasetNameCache }
      for (const item of page.items) {
        loaded.push({ label: item.name, value: item.id })
        cache[item.id] = item.name
      }
      const loadComplete = loaded.length >= page.total
      remoteBindings.value = [
        ...remoteBindings.value.slice(0, index),
        {
          ...current,
          datasetListItems: loaded,
          datasetNameCache: cache,
          datasetTotal: page.total,
          datasetPage: nextPage,
          datasetLoading: false,
          datasetLoadComplete: loadComplete,
        },
        ...remoteBindings.value.slice(index + 1),
      ]
    } catch (err) {
      if (datasetRequestSeqByIndex.get(index) !== seq) {
        return
      }
      message.error(err instanceof Error ? err.message : '加载数据集失败')
      const current = remoteBindings.value[index]
      if (current !== undefined) {
        remoteBindings.value = [
          ...remoteBindings.value.slice(0, index),
          { ...current, datasetLoading: false },
          ...remoteBindings.value.slice(index + 1),
        ]
      }
    }
  }

  function onDatasetSearch(index: number, keyword: string): void {
    const existing = datasetSearchTimers.get(index)
    if (existing !== undefined) {
      clearTimeout(existing)
    }
    const timer = setTimeout(() => {
      const next = [...remoteBindings.value]
      const binding = next[index]
      if (binding === undefined) {
        return
      }
      next[index] = { ...binding, datasetKeyword: keyword.trim() }
      remoteBindings.value = next
      void loadDatasetsForBinding(index, true)
    }, REMOTE_KNOWLEDGE_DATASET_SEARCH_DEBOUNCE_MS)
    datasetSearchTimers.set(index, timer)
  }

  function onDatasetScroll(index: number, event: Event): void {
    const binding = remoteBindings.value[index]
    if (binding === undefined || binding.datasetLoading) {
      return
    }
    if (binding.datasetListItems.length >= binding.datasetTotal) {
      return
    }
    const el = event.currentTarget as HTMLElement | null
    if (el === null) {
      return
    }
    if (el.scrollTop + el.clientHeight >= el.scrollHeight - REMOTE_KNOWLEDGE_DATASET_SCROLL_BOTTOM_GAP_PX) {
      void loadDatasetsForBinding(index, false)
    }
  }

  function onDatasetSelectionChange(index: number, ids: string[]): void {
    const binding = remoteBindings.value[index]
    if (binding === undefined) {
      return
    }
    const nameCache = binding.datasetNameCache
    const datasets = ids.map((id) => ({
      id,
      name: nameCache[id] ?? binding.datasets.find((d) => d.id === id)?.name ?? id,
    }))
    const next = [...remoteBindings.value]
    next[index] = { ...binding, datasets }
    remoteBindings.value = next
  }

  /** 保存前校验；失败时返回 false */
  function validateBeforeSave(): boolean {
    for (const editor of remoteBindings.value) {
      const connectionId = editor.connectionId.trim()
      if (connectionId !== '' && editor.datasets.length === 0) {
        message.warning('每个外部知识库连接至少选择一个数据集')
        return false
      }
    }
    return true
  }

  function ensureDatasetsLoadedForBindings(): void {
    for (let i = 0; i < remoteBindings.value.length; i += 1) {
      const binding = remoteBindings.value[i]
      if (binding.connectionId.trim() !== '' && binding.datasetListItems.length === 0 && !binding.datasetLoading) {
        void loadDatasetsForBinding(i, true)
      }
    }
  }

  return {
    corpora,
    remoteConnections,
    formLocalKeys,
    remoteBindings,
    corpusFilter,
    enabledCorpora,
    filteredCorpora,
    localSelectionSummary,
    enabledRemoteConnections,
    loadCatalog,
    resetKnowledgeForm,
    applyKnowledges,
    buildKnowledges,
    isLocalSelected,
    toggleLocal,
    clearLocal,
    addRemoteBinding,
    removeRemoteBinding,
    onRemoteConnectionChange,
    datasetIdsForBinding,
    datasetOptionsForBinding,
    loadDatasetsForBinding,
    onDatasetSearch,
    onDatasetScroll,
    onDatasetSelectionChange,
    validateBeforeSave,
    ensureDatasetsLoadedForBindings,
  }
}