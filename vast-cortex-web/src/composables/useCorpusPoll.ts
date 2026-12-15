import { getCorpus } from '@/api/rag'
import {
  RAG_REBUILD_BUILDING_WAIT_MS,
  RAG_STATUS_POLL_INTERVAL_MS,
  RAG_STATUS_POLL_MAX_CONSECUTIVE_ERRORS,
  RAG_STATUS_POLL_MAX_MS,
} from '@/constants'
import type { RagCorpusDetail } from '@/types/admin'
import { isFreshReadyAfterRebuild } from '@/utils/corpusRebuildFeedback'
import { corpusHasProcessingDocuments } from '@/utils/ragStatus'
import { useMessage } from 'naive-ui'

export interface CorpusPollCallbacks {
  onUpdate: (detail: RagCorpusDetail) => void
  onStopped?: () => void
  onPollError?: (key: string, message: string) => void
  /** 202 受理后等待窗口内始终未进入 BUILDING */
  onRebuildStalled?: (detail: RagCorpusDetail) => void
  /** 见过 BUILDING 后进入终态，或检测到 rebuild 已快速完成 */
  onRebuildFinished?: (detail: RagCorpusDetail) => void
}

interface KeyPollState {
  pollStartedAtMs: number
  seenBuilding: boolean
  consecutivePollErrors: number
  lastDetail: RagCorpusDetail | null
  trackRebuild: boolean
  trackDocuments: boolean
}

/**
 * 单库 / 多库 rebuild 后轮询 index.status；MANAGED 文件 PARSING/INDEXING 时续轮询。
 * 模块级单例使用；页面 onUnmounted 应调用 stopPoll 停止。
 */
export function useCorpusPoll(callbacks: CorpusPollCallbacks) {
  const activeKeys = new Map<string, KeyPollState>()
  let pollTimer: number | null = null

  function stopTimer(): void {
    if (pollTimer != null) {
      window.clearInterval(pollTimer)
      pollTimer = null
    }
  }

  function removeKey(key: string): void {
    activeKeys.delete(key)
    if (activeKeys.size === 0) {
      stopTimer()
    }
  }

  function shouldKeepForDocuments(state: KeyPollState): boolean {
    if (!state.trackDocuments) {
      return false
    }
    return corpusHasProcessingDocuments(state.lastDetail?.documentStats)
  }

  function finishKey(key: string, notifyStalled: boolean): void {
    const state = activeKeys.get(key)
    if (state == null) {
      return
    }
    if (shouldKeepForDocuments(state)) {
      state.trackRebuild = false
      return
    }
    removeKey(key)
    if (notifyStalled && state.lastDetail != null && callbacks.onRebuildStalled != null) {
      callbacks.onRebuildStalled(state.lastDetail)
    }
    if (activeKeys.size === 0 && callbacks.onStopped != null) {
      callbacks.onStopped()
    }
  }

  function stopPoll(): void {
    stopTimer()
    activeKeys.clear()
    if (callbacks.onStopped != null) {
      callbacks.onStopped()
    }
  }

  function stopPollKey(key: string): void {
    if (!activeKeys.has(key)) {
      return
    }
    finishKey(key, false)
  }

  function startTimerIfNeeded(): void {
    if (pollTimer != null) {
      return
    }
    pollTimer = window.setInterval(() => {
      for (const key of activeKeys.keys()) {
        void tickKey(key)
      }
    }, RAG_STATUS_POLL_INTERVAL_MS)
  }

  function mergePollState(
    key: string,
    patch: Partial<Pick<KeyPollState, 'trackRebuild' | 'trackDocuments' | 'seenBuilding'>>,
  ): void {
    const existing = activeKeys.get(key)
    if (existing != null) {
      if (patch.trackRebuild === true) {
        existing.trackRebuild = true
      }
      if (patch.trackDocuments === true) {
        existing.trackDocuments = true
      }
      if (patch.seenBuilding === true) {
        existing.seenBuilding = true
      }
      return
    }
    activeKeys.set(key, {
      pollStartedAtMs: Date.now(),
      seenBuilding: patch.seenBuilding === true,
      consecutivePollErrors: 0,
      lastDetail: null,
      trackRebuild: patch.trackRebuild === true,
      trackDocuments: patch.trackDocuments === true,
    })
  }

  async function tickKey(key: string): Promise<void> {
    const state = activeKeys.get(key)
    if (state == null) {
      return
    }
    try {
      const detail = await getCorpus(key)
      if (!activeKeys.has(key)) {
        return
      }
      state.lastDetail = detail
      callbacks.onUpdate(detail)
      state.consecutivePollErrors = 0

      const elapsedMs = Date.now() - state.pollStartedAtMs

      if (state.trackRebuild) {
        let status = ''
        if (detail.index != null) {
          status = detail.index.status
        }
        if (status === 'BUILDING') {
          state.seenBuilding = true
          return
        }
        if (!state.seenBuilding && isFreshReadyAfterRebuild(detail, state.pollStartedAtMs)) {
          if (callbacks.onRebuildFinished != null) {
            callbacks.onRebuildFinished(detail)
          }
          finishKey(key, false)
          return
        }
        if (state.seenBuilding) {
          if (callbacks.onRebuildFinished != null) {
            callbacks.onRebuildFinished(detail)
          }
          finishKey(key, false)
          return
        }
        if (elapsedMs >= RAG_REBUILD_BUILDING_WAIT_MS) {
          finishKey(key, true)
          return
        }
      }

      if (state.trackDocuments) {
        if (!corpusHasProcessingDocuments(detail.documentStats)) {
          state.trackDocuments = false
          if (!state.trackRebuild) {
            finishKey(key, false)
          }
        } else if (!state.trackRebuild && elapsedMs >= RAG_STATUS_POLL_MAX_MS) {
          finishKey(key, false)
        }
        return
      }

      if (state.trackRebuild && elapsedMs >= RAG_STATUS_POLL_MAX_MS) {
        finishKey(key, true)
      }
    } catch {
      if (!activeKeys.has(key)) {
        return
      }
      state.consecutivePollErrors += 1
      if (state.consecutivePollErrors >= RAG_STATUS_POLL_MAX_CONSECUTIVE_ERRORS) {
        if (callbacks.onPollError != null) {
          callbacks.onPollError(key, '语料库状态轮询连续失败，已暂停；可点「刷新」重试')
        } else {
          useMessage().warning('语料库状态轮询连续失败，已暂停；可点「刷新」重试')
        }
        finishKey(key, false)
      }
    }
  }

  function ensurePoll(key: string, initialStatus?: string): void {
    if (key === '') {
      return
    }
    mergePollState(key, {
      trackRebuild: true,
      seenBuilding: initialStatus === 'BUILDING',
    })
    startTimerIfNeeded()
    void tickKey(key)
  }

  function ensureDocumentActivityPoll(key: string): void {
    if (key === '') {
      return
    }
    mergePollState(key, { trackDocuments: true })
    startTimerIfNeeded()
    void tickKey(key)
  }

  function isPollingKey(key: string): boolean {
    return activeKeys.has(key)
  }

  return {
    ensurePoll,
    ensureDocumentActivityPoll,
    stopPoll,
    stopPollKey,
    isPolling(): boolean {
      return pollTimer != null
    },
    isPollingKey,
    pollingKeys(): string[] {
      return Array.from(activeKeys.keys())
    },
  }
}

/** 详情快照是否仍有文件在处理中 */
export function detailHasProcessingDocuments(detail: RagCorpusDetail | null | undefined): boolean {
  if (detail == null) {
    return false
  }
  return corpusHasProcessingDocuments(detail.documentStats)
}