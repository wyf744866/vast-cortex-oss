import http from '@/api/http'

/** 单键覆盖视图；null 为系统默认。value 为场景别名或目录模型 id。 */
export interface OverrideCell {
  value: string
  label?: string | null
  usable: boolean
}

/** 五键覆盖视图：default / vision / embedding / rerank / ocr，null 为系统默认 */
export interface ProjectModelKeysView {
  default: OverrideCell | null
  vision: OverrideCell | null
  embedding: OverrideCell | null
  rerank: OverrideCell | null
  ocr: OverrideCell | null
}

/** 一个项目的覆盖快照（覆盖端点响应行） */
export interface ProjectModelOverridesView {
  project: string
  models: ProjectModelKeysView
}

/** 覆盖写入体；null / 缺省表示清除该键（回到系统默认） */
export interface ProjectModelOverrideWriteBody {
  default?: string | null
  vision?: string | null
  embedding?: string | null
  rerank?: string | null
  ocr?: string | null
}

export interface MatrixResourceItem {
  name: string
  enabled: boolean
}

/** 项目 × 资源矩阵单行 */
export interface ProjectMatrixRow {
  project: string
  apiKeyId: string
  models: ProjectModelKeysView
  knowledge: MatrixResourceItem[]
  mcp: MatrixResourceItem[]
  evaluation: MatrixResourceItem[]
}

/** 项目 × 资源矩阵（一次全量返回，不分页） */
export function listProjectMatrix(): Promise<ProjectMatrixRow[]> {
  return http.get<ProjectMatrixRow[]>('/projects/matrix').then((r) => r.data)
}

/** 全部项目的模型覆盖（仅含有覆盖行的项目；编辑器用） */
export function listProjectModelOverrides(): Promise<ProjectModelOverridesView[]> {
  return http.get<ProjectModelOverridesView[]>('/project-model-overrides').then((r) => r.data)
}

/** 按项目写入覆盖；inference 键变化会递增 revision，chat 键即时生效 */
export function saveProjectModelOverrides(
  project: string,
  body: ProjectModelOverrideWriteBody,
): Promise<ProjectModelOverridesView> {
  return http
    .put<ProjectModelOverridesView>(`/project-model-overrides/${encodeURIComponent(project)}`, body)
    .then((r) => r.data)
}
