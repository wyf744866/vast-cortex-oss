import type { RagCorpusDetail } from '@/types/admin'

const REBUILD_READY_MESSAGE_PATTERN = /^ready: \d+ chunks$/

/** rebuild 很快完成：READY 且 updatedAt 严格在受理之后刷新（避免旧 READY 误判）。 */
export function isFreshReadyAfterRebuild(detail: RagCorpusDetail, pollStartedAtMs: number): boolean {
  if (detail.index == null) {
    return false
  }
  if (detail.index.status !== 'READY') {
    return false
  }
  const msg = detail.index.message ?? ''
  if (!REBUILD_READY_MESSAGE_PATTERN.test(msg)) {
    return false
  }
  return detail.index.updatedAtEpochMs >= pollStartedAtMs
}

export function isUpToDateSkipMessage(message: string): boolean {
  return message.includes('already up to date')
}
