import { NTooltip } from 'naive-ui'
import { h, type VNode } from 'vue'

/** 表格预览最多展示几个项目名，超出用「等 n 个」收束。 */
export const PROJECTS_PREVIEW_MAX = 2

export interface ProjectAnnotationView {
  text: string
  full: string
  isEmpty: boolean
}

/** 空 → emptyLabel；少 → 全列；多 →「a, b 等 n 个」，full 供悬停看全量。 */
export function formatProjectAnnotation(
  projects: string[] | null | undefined,
  emptyLabel: string,
): ProjectAnnotationView {
  const list = projects ?? []
  if (list.length === 0) {
    return { text: emptyLabel, full: emptyLabel, isEmpty: true }
  }
  const full = list.join(', ')
  if (list.length <= PROJECTS_PREVIEW_MAX) {
    return { text: full, full, isEmpty: false }
  }
  const head = list.slice(0, PROJECTS_PREVIEW_MAX).join(', ')
  return {
    text: `${head} 等 ${list.length} 个`,
    full,
    isEmpty: false,
  }
}

/** 渲染关联项目单元格：空态灰显；超长预览悬停看全量。 */
export function renderProjectAnnotationCell(
  projects: string[] | null | undefined,
  emptyLabel: string,
): VNode {
  const view = formatProjectAnnotation(projects, emptyLabel)
  if (view.isEmpty) {
    return h('span', { class: 'projects-all' }, view.text)
  }
  if (view.text === view.full) {
    return h('span', view.text)
  }
  return h(
    NTooltip,
    { trigger: 'hover' },
    {
      trigger: () => h('span', { class: 'projects-preview' }, view.text),
      default: () => view.full,
    },
  )
}
