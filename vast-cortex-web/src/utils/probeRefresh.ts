import {
  PROBE_REFRESH_POLL_INTERVAL_MS,
  PROBE_REFRESH_POLL_MAX_MS,
} from '@/constants/probe'

function sleep(ms: number): Promise<void> {
  return new Promise((resolve) => {
    window.setTimeout(resolve, ms)
  })
}

function normalizeProbeAt(value: string | null | undefined): string {
  if (value == null) {
    return ''
  }
  return value
}

/**
 * 轮询直到 lastProbeAt 相对触发前发生变化，或到达上限。
 */
export async function waitForLastProbeAtChange(
  previousLastProbeAt: string | null | undefined,
  fetchLastProbeAt: () => Promise<string | null | undefined>,
): Promise<'updated' | 'timeout'> {
  const previous = normalizeProbeAt(previousLastProbeAt)
  const started = Date.now()
  while (Date.now() - started < PROBE_REFRESH_POLL_MAX_MS) {
    await sleep(PROBE_REFRESH_POLL_INTERVAL_MS)
    let currentRaw: string | null | undefined
    try {
      currentRaw = await fetchLastProbeAt()
    } catch {
      continue
    }
    const current = normalizeProbeAt(currentRaw)
    if (current !== '' && current !== previous) {
      return 'updated'
    }
  }
  return 'timeout'
}
