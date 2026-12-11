import { onMounted, ref } from 'vue'

const STORAGE_PREFIX = 'vc-table-col-width:'
const COL_MIN_WIDTH = 72

export function useResizableTableColumns(tableId: string) {
  const widths = ref<Record<string, number>>({})

  function load(): void {
    try {
      const raw = localStorage.getItem(STORAGE_PREFIX + tableId)
      if (raw == null || raw === '') {
        widths.value = {}
        return
      }
      const parsed = JSON.parse(raw) as Record<string, number>
      widths.value = parsed
    } catch {
      widths.value = {}
    }
  }

  function persist(): void {
    localStorage.setItem(STORAGE_PREFIX + tableId, JSON.stringify(widths.value))
  }

  /** 有缓存用缓存；未传 defaultWidth 时返回 undefined，供弹性列占满剩余宽度。 */
  function colWidth(key: string, defaultWidth?: number): number | undefined {
    const saved = widths.value[key]
    if (saved != null && saved >= COL_MIN_WIDTH) {
      return saved
    }
    return defaultWidth
  }

  function onColumnResize(
    _resizedWidth: number,
    limitedWidth: number,
    column: { key?: string | number },
  ): void {
    if (column.key == null) {
      return
    }
    const key = String(column.key)
    widths.value[key] = limitedWidth
    persist()
  }

  onMounted(() => {
    load()
  })

  return {
    colWidth,
    onColumnResize,
  }
}
