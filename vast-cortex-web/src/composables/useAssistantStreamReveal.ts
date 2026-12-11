import {
  AGENT_STREAM_REVEAL_BACKLOG_THRESHOLD,
  AGENT_STREAM_REVEAL_CHARS_PER_TICK,
  AGENT_STREAM_REVEAL_DRAIN_CHARS_PER_TICK,
  AGENT_STREAM_REVEAL_DRAIN_INTERVAL_MS,
  AGENT_STREAM_REVEAL_END_CHARS_PER_TICK,
  AGENT_STREAM_REVEAL_END_INTERVAL_MS,
  AGENT_STREAM_REVEAL_INTERVAL_MS,
} from '@/constants'

type AppendContentFn = (assistantId: string, delta: string) => void
type AfterFrameFn = () => void
type OnRevealCompleteFn = (assistantId: string) => void

interface RevealTickConfig {
  intervalMs: number
  charsPerTick: number
}

export interface StreamRevealOptions {
  charsPerTick?: number
  intervalMs?: number
  backlogThreshold?: number
  endCharsPerTick?: number
  endIntervalMs?: number
  drainCharsPerTick?: number
  drainIntervalMs?: number
}

interface ResolvedStreamRevealOptions {
  charsPerTick: number
  intervalMs: number
  backlogThreshold: number
  endCharsPerTick: number
  endIntervalMs: number
  drainCharsPerTick: number
  drainIntervalMs: number
}

function resolveOptions(options?: StreamRevealOptions): ResolvedStreamRevealOptions {
  let charsPerTick = AGENT_STREAM_REVEAL_CHARS_PER_TICK
  if (options != null && options.charsPerTick != null) {
    charsPerTick = options.charsPerTick
  }
  let intervalMs = AGENT_STREAM_REVEAL_INTERVAL_MS
  if (options != null && options.intervalMs != null) {
    intervalMs = options.intervalMs
  }
  let backlogThreshold = AGENT_STREAM_REVEAL_BACKLOG_THRESHOLD
  if (options != null && options.backlogThreshold != null) {
    backlogThreshold = options.backlogThreshold
  }
  let endCharsPerTick = AGENT_STREAM_REVEAL_END_CHARS_PER_TICK
  if (options != null && options.endCharsPerTick != null) {
    endCharsPerTick = options.endCharsPerTick
  }
  let endIntervalMs = AGENT_STREAM_REVEAL_END_INTERVAL_MS
  if (options != null && options.endIntervalMs != null) {
    endIntervalMs = options.endIntervalMs
  }
  let drainCharsPerTick = AGENT_STREAM_REVEAL_DRAIN_CHARS_PER_TICK
  if (options != null && options.drainCharsPerTick != null) {
    drainCharsPerTick = options.drainCharsPerTick
  }
  let drainIntervalMs = AGENT_STREAM_REVEAL_DRAIN_INTERVAL_MS
  if (options != null && options.drainIntervalMs != null) {
    drainIntervalMs = options.drainIntervalMs
  }
  return {
    charsPerTick,
    intervalMs,
    backlogThreshold,
    endCharsPerTick,
    endIntervalMs,
    drainCharsPerTick,
    drainIntervalMs,
  }
}

/**
 * 将 SSE delta 入队，按固定时间间隔逐字揭示（非每帧多字，避免 60fps×N 字过快）。
 */
export function useAssistantStreamReveal(
  appendContent: AppendContentFn,
  afterFrame?: AfterFrameFn,
  options?: StreamRevealOptions,
) {
  const revealOptions = resolveOptions(options)
  let timerId: ReturnType<typeof setTimeout> | null = null
  let targetAssistantId = ''
  let pending = ''
  let streamEnded = false
  let onComplete: OnRevealCompleteFn | null = null

  function cancelTimer(): void {
    if (timerId != null) {
      clearTimeout(timerId)
      timerId = null
    }
  }

  function reset(): void {
    cancelTimer()
    targetAssistantId = ''
    pending = ''
    streamEnded = false
    onComplete = null
  }

  function resolveTickConfig(): RevealTickConfig {
    if (streamEnded && pending.length > revealOptions.backlogThreshold) {
      return {
        intervalMs: revealOptions.drainIntervalMs,
        charsPerTick: revealOptions.drainCharsPerTick,
      }
    }
    if (streamEnded) {
      return {
        intervalMs: revealOptions.endIntervalMs,
        charsPerTick: revealOptions.endCharsPerTick,
      }
    }
    return {
      intervalMs: revealOptions.intervalMs,
      charsPerTick: revealOptions.charsPerTick,
    }
  }

  function invokeCompleteIfReady(): void {
    if (!streamEnded || onComplete == null) {
      return
    }
    if (pending.length > 0 || timerId != null) {
      return
    }
    const cb = onComplete
    const id = targetAssistantId
    onComplete = null
    cb(id)
  }

  function revealTick(): void {
    timerId = null
    if (targetAssistantId === '') {
      return
    }
    const config = resolveTickConfig()
    if (pending.length === 0) {
      invokeCompleteIfReady()
      return
    }
    let take = config.charsPerTick
    if (take > pending.length) {
      take = pending.length
    }
    const slice = pending.slice(0, take)
    pending = pending.slice(take)
    appendContent(targetAssistantId, slice)
    if (afterFrame != null) {
      afterFrame()
    }
    if (pending.length > 0) {
      timerId = setTimeout(revealTick, config.intervalMs)
      return
    }
    invokeCompleteIfReady()
  }

  function scheduleReveal(): void {
    if (timerId != null) {
      return
    }
    const config = resolveTickConfig()
    timerId = setTimeout(revealTick, config.intervalMs)
  }

  function enqueue(assistantId: string, delta: string): void {
    if (assistantId !== targetAssistantId) {
      cancelTimer()
      pending = ''
      streamEnded = false
      onComplete = null
      targetAssistantId = assistantId
    }
    pending += delta
    scheduleReveal()
  }

  function markStreamEnded(assistantId: string, complete: OnRevealCompleteFn): void {
    if (assistantId !== targetAssistantId) {
      complete(assistantId)
      return
    }
    streamEnded = true
    onComplete = complete
    if (pending.length === 0 && timerId == null) {
      invokeCompleteIfReady()
      return
    }
    if (timerId == null) {
      scheduleReveal()
    }
  }

  function flushImmediate(assistantId: string): void {
    if (assistantId !== targetAssistantId) {
      return
    }
    cancelTimer()
    if (pending !== '') {
      appendContent(targetAssistantId, pending)
      pending = ''
      if (afterFrame != null) {
        afterFrame()
      }
    }
    streamEnded = false
    onComplete = null
  }

  function getTargetId(): string {
    return targetAssistantId
  }

  function hasPending(assistantId: string): boolean {
    if (assistantId !== targetAssistantId) {
      return false
    }
    return pending.length > 0
  }

  function isDraining(assistantId: string): boolean {
    if (assistantId !== targetAssistantId) {
      return false
    }
    if (pending.length > 0) {
      return true
    }
    return timerId != null
  }

  return {
    enqueue,
    markStreamEnded,
    flushImmediate,
    reset,
    getTargetId,
    hasPending,
    isDraining,
  }
}
