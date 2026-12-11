import { getRagAggregateStatus } from '@/api/rag'
import type { RagIndexStatus } from '@/types/admin'
import { ref } from 'vue'

/** 知识库列表顶栏「整体状态」快照（仅加载/刷新时拉取，不轮询） */
export const aggregateStatus = ref<RagIndexStatus | null>(null)

export async function refreshAggregateStatus(): Promise<RagIndexStatus> {
  const status = await getRagAggregateStatus()
  aggregateStatus.value = status
  return status
}

export function useAggregatePoll() {
  return {
    aggregateStatus,
    refreshStatus: refreshAggregateStatus,
  }
}
