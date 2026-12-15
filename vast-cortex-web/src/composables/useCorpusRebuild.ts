import { toApiError } from '@/api/http'
import { rebuildCorpus } from '@/api/rag'
import { rebuildingKeys, setCorpusRebuilding } from '@/composables/corpusRebuildState'
import { refreshAggregateStatus } from '@/composables/useAggregatePoll'
import { detailHasProcessingDocuments, useCorpusPoll } from '@/composables/useCorpusPoll'
import type { RagCorpusDetail } from '@/types/admin'
import { ragStatusLabel } from '@/utils/ragStatus'
import { isUpToDateSkipMessage } from '@/utils/corpusRebuildFeedback'
import { useMessage, useNotification, type MessageApi, type NotificationApi } from 'naive-ui'
import { onMounted, onUnmounted } from 'vue'

export interface CorpusRebuildOptions {
  onDetailUpdate?: (detail: RagCorpusDetail) => void
}

export interface RequestRebuildOptions {
  /** 是否轮询单库进度（列表页 / 详情页在停留期间均应传 true） */
  pollProgress?: boolean
}

const detailListeners = new Set<(detail: RagCorpusDetail) => void>()

interface RebuildUiBridge {
  message: MessageApi
  notification: NotificationApi
}

let uiBridge: RebuildUiBridge | null = null
let sharedPoll: ReturnType<typeof useCorpusPoll> | null = null

function corpusLabel(detail: RagCorpusDetail): string {
  if (detail.displayName !== '') {
    return detail.displayName
  }
  return detail.key
}

function notifyDetailListeners(detail: RagCorpusDetail): void {
  for (const listener of detailListeners) {
    listener(detail)
  }
}

function refreshAggregateAfterCorpusPollEnd(): void {
  void refreshAggregateStatus().catch(() => {
    // 刷新失败保留上次快照
  })
}

function notifyRebuildStalled(detail: RagCorpusDetail): void {
  setCorpusRebuilding(detail.key, false)
  refreshAggregateAfterCorpusPollEnd()
  if (uiBridge == null) {
    return
  }
  let content = '重建请求已受理，但索引长时间未进入构建中。'
  if (detail.index != null && detail.index.message !== '') {
    content += ` 当前：${ragStatusLabel(detail.index.status)}（${detail.index.message}）`
  }
  uiBridge.notification.warning({
    title: `${corpusLabel(detail)} 重建进度异常`,
    content,
    duration: 8000,
  })
}

function notifyFinished(detail: RagCorpusDetail): void {
  setCorpusRebuilding(detail.key, false)
  refreshAggregateAfterCorpusPollEnd()
  if (uiBridge == null) {
    return
  }
  let status = 'EMPTY'
  if (detail.index != null) {
    status = detail.index.status
  }
  const label = corpusLabel(detail)
  if (status === 'READY') {
    uiBridge.message.success(`${label} 索引重建完成`)
    return
  }
  if (status === 'FAILED') {
    let failMsg = '索引构建失败'
    if (detail.index != null && detail.index.message !== '') {
      failMsg += `：${detail.index.message}`
    }
    uiBridge.notification.error({
      title: `${label} 构建失败`,
      content: failMsg,
      duration: 8000,
    })
    return
  }
  uiBridge.message.info(`${label} 构建结束，状态：${ragStatusLabel(status)}`)
}

function notifyPollError(key: string, msg: string): void {
  setCorpusRebuilding(key, false)
  refreshAggregateAfterCorpusPollEnd()
  if (uiBridge != null) {
    uiBridge.message.warning(msg)
  }
}

function getSharedPoll(): ReturnType<typeof useCorpusPoll> {
  if (sharedPoll == null) {
    sharedPoll = useCorpusPoll({
      onUpdate: notifyDetailListeners,
      onRebuildStalled: notifyRebuildStalled,
      onRebuildFinished: notifyFinished,
      onPollError: notifyPollError,
    })
  }
  return sharedPoll
}

function startProgressPoll(key: string, initialStatus?: string): void {
  if (key === '') {
    return
  }
  setCorpusRebuilding(key, true)
  getSharedPoll().ensurePoll(key, initialStatus)
}

/** 列表加载后：对 BUILDING 语料库启动单库轮询 */
export function syncProgressPollFromCorpora(rows: RagCorpusDetail[]): void {
  const poll = getSharedPoll()
  for (const row of rows) {
    if (row.key === '') {
      continue
    }
    if (row.index != null && row.index.status === 'BUILDING') {
      startProgressPoll(row.key, row.index.status)
    }
    if (detailHasProcessingDocuments(row)) {
      poll.ensureDocumentActivityPoll(row.key)
    }
  }
}

/** 详情页：MANAGED 文件解析/入库进行中时轮询 */
export function syncDocumentActivityPoll(detail: RagCorpusDetail | null | undefined): void {
  if (detail == null || detail.key === '') {
    return
  }
  if (!detailHasProcessingDocuments(detail)) {
    return
  }
  getSharedPoll().ensureDocumentActivityPoll(detail.key)
}

export function stopAllProgressPoll(): void {
  for (const key of Object.keys(rebuildingKeys.value)) {
    setCorpusRebuilding(key, false)
  }
  getSharedPoll().stopPoll()
}

export function stopProgressPollKey(key: string): void {
  if (key === '') {
    return
  }
  setCorpusRebuilding(key, false)
  getSharedPoll().stopPollKey(key)
}

export function useCorpusRebuild(options: CorpusRebuildOptions = {}) {
  const message = useMessage()
  const notification = useNotification()
  const corpusPoll = getSharedPoll()

  onMounted(() => {
    uiBridge = { message, notification }
    if (options.onDetailUpdate != null) {
      detailListeners.add(options.onDetailUpdate)
    }
  })

  onUnmounted(() => {
    if (options.onDetailUpdate != null) {
      detailListeners.delete(options.onDetailUpdate)
    }
  })

  async function requestRebuild(
    key: string,
    row?: RagCorpusDetail | null,
    rebuildOptions?: RequestRebuildOptions,
  ): Promise<void> {
    if (key === '') {
      return
    }
    if (rebuildingKeys.value[key] === true) {
      return
    }

    const origin = row?.origin ?? ''
    if (origin === 'MANAGED') {
      message.warning('自建库请使用语料页的解析/入库操作，不支持整库重建。')
      return
    }

    const pollProgress = rebuildOptions?.pollProgress === true

    try {
      await rebuildCorpus(key)
      message.success(`已受理 ${key} 的重建请求`)

      if (!pollProgress) {
        return
      }

      let initialStatus = ''
      if (row != null && row.index != null) {
        initialStatus = row.index.status
      }
      startProgressPoll(key, initialStatus)
    } catch (err) {
      const apiErr = toApiError(err)
      if (isUpToDateSkipMessage(apiErr.message)) {
        message.info('索引已是最新，无需重建。', { duration: 6000 })
        return
      }
      if (apiErr.code === 'llm_unavailable') {
        notification.warning({
          title: '无法重建索引',
          content: apiErr.message || 'Embedding 未激活或不可用，请先在「模型配置」页激活 Embedding 模型。',
          duration: 8000,
        })
        return
      }
      if (apiErr.code === 'conflict') {
        if (origin === 'MANAGED') {
          message.warning(apiErr.message || '自建库不支持整库重建。')
          return
        }
        message.warning(apiErr.message || '该库正在重建中，正在同步进度…')
        if (!pollProgress) {
          return
        }
        let initialStatus = 'BUILDING'
        if (row != null && row.index != null && row.index.status !== '') {
          initialStatus = row.index.status
        }
        startProgressPoll(key, initialStatus)
        return
      }
      if (apiErr.code === 'rag_error' || apiErr.code === 'bad_request') {
        message.error(apiErr.message)
        return
      }
      message.error(apiErr.message || '重建失败')
    }
  }

  function isRebuilding(key: string): boolean {
    return rebuildingKeys.value[key] === true
  }

  return {
    rebuildingKeys,
    isRebuilding,
    requestRebuild,
    ensureProgressPoll: startProgressPoll,
    ensureDocumentActivityPoll: corpusPoll.ensureDocumentActivityPoll,
    stopPoll: corpusPoll.stopPoll,
  }
}
