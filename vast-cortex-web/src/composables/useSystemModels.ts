import { listSystemModels, type SystemModelAssignment } from '@/api/systemModels'
import { ref } from 'vue'

const DEFAULT_ALIAS = 'default'

/** 壳与模型页共享：系统模型别名，不看旧激活槽 */
const assignments = ref<SystemModelAssignment[] | null>(null)
const loading = ref(false)
/** 至少完成过一次 refresh（成功或失败），用于避免加载前闪横幅 */
const settled = ref(false)

/** 并发 refresh 共享同一请求，避免 Layout + ModelsView 双打 /system-models */
let inFlight: Promise<void> | null = null

export function useSystemModels() {
  async function refresh(): Promise<void> {
    if (inFlight != null) {
      return inFlight
    }
    loading.value = true
    const run = (async () => {
      try {
        assignments.value = await listSystemModels()
      } catch {
        // 失败时保留上次成功快照；若从未成功则保持 null，由 defaultPresent 不露出横幅
      } finally {
        loading.value = false
        settled.value = true
        inFlight = null
      }
    })()
    inFlight = run
    return run
  }

  function aliasModelId(alias: string): string {
    if (assignments.value == null) {
      return ''
    }
    for (const row of assignments.value) {
      if (row.alias === alias && row.modelId != null && row.modelId !== '') {
        return row.modelId
      }
    }
    return ''
  }

  function aliasPresent(alias: string): boolean {
    if (assignments.value == null) {
      return true
    }
    return aliasModelId(alias) !== ''
  }

  function defaultPresent(): boolean {
    return aliasPresent(DEFAULT_ALIAS)
  }

  return {
    assignments,
    loading,
    settled,
    refresh,
    aliasModelId,
    aliasPresent,
    defaultPresent,
  }
}
