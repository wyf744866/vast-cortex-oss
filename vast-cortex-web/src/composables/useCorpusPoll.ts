import { getCorpus } from '@/api/rag'
import {
  RAG_REBUILD_BUILDING_WAIT_MS,
  RAG_STATUS_POLL_INTERVAL_MS,
  RAG_STATUS_POLL_MAX_CONSECUTIVE_ERRORS,
  RAG_STATUS_POLL_MAX_MS,
} from '@/constants'
import type { RagCorpusDetail } from '@/types/admin'
import { isFreshReadyAfterRebuild } from '@/utils/corpusRebuildFeedback'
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
}

/**
 * 单库 / 多库 rebuild 后轮询 index.status：先等 BUILDING，再等终态。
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

  function finishKey(key: string, notifyStalled: boolean): void {
    const state = activeKeys.get(key)
    activeKeys.delete(key)
    if (activeKeys.size === 0) {
      stopTimer()
    }
    if (notifyStalled && state != null && state.lastDetail != null && callbacks.onRebuildStalled != null) {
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
      const elapsedMs = Date.now() - state.pollStartedAtMs
      if (elapsedMs >= RAG_REBUILD_BUILDING_WAIT_MS) {
        finishKey(key, true)
        return
      }
      if (elapsedMs >= RAG_STATUS_POLL_MAX_MS) {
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
    if (activeKeys.has(key)) {
      return
    }
    activeKeys.set(key, {
      pollStartedAtMs: Date.now(),
      seenBuilding: initialStatus === 'BUILDING',
      consecutivePollErrors: 0,
      lastDetail: null,
    })
    startTimerIfNeeded()
    void tickKey(key)
  }

  function isPollingKey(key: string): boolean {
    return activeKeys.has(key)
  }

  return {
    ensurePoll,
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
