import { ref } from 'vue'

/** 列表页 / 详情页共享：哪些语料库正在重建 */
export const rebuildingKeys = ref<Record<string, boolean>>({})

export function setCorpusRebuilding(key: string, active: boolean): void {
  if (active) {
    rebuildingKeys.value[key] = true
    return
  }
  delete rebuildingKeys.value[key]
}

export function hasActiveCorpusRebuilds(): boolean {
  return Object.keys(rebuildingKeys.value).length > 0
}
