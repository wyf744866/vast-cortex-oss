import http from '@/api/http'
import type { SkillDetail, SkillView } from '@/types/admin'

export interface SkillInstallPrepareResult {
  draftId: string
  expiresAtEpochSec: number
  name: string
  description: string
  packageSource: string
  metadata: Record<string, unknown>
  requiredTools: string[]
  knowledgeCorpora: string[]
  enabled: boolean
  runtimeNameExists: boolean
  resourceCount: number
}

export interface SkillComposePrepareBody {
  name: string
  description: string
  body: string
  schemaVersion?: number
  maxCapability?: string
  requiredTools?: string[]
  knowledgeCorpora?: string[]
  enabled?: boolean
}

export interface SkillBoundTool {
  name: string
  description: string
}

export function listSkills(): Promise<SkillView[]> {
  return http.get<SkillView[]>('/skills').then((r) => r.data)
}

export function getSkillDetail(name: string): Promise<SkillDetail> {
  return http.get<SkillDetail>(`/skills/${encodeURIComponent(name)}`).then((r) => r.data)
}

export function listSkillBoundTools(): Promise<SkillBoundTool[]> {
  return http.get<SkillBoundTool[]>('/skills/bound-tools').then((r) => r.data)
}

export function setSkillEnabled(name: string, enabled: boolean): Promise<SkillView> {
  return http
    .put<SkillView>(`/skills/${encodeURIComponent(name)}/enabled`, { enabled })
    .then((r) => r.data)
}

export function deleteSkill(name: string): Promise<void> {
  return http.delete(`/skills/${encodeURIComponent(name)}`).then(() => undefined)
}

export function prepareSkillUpload(file: File): Promise<SkillInstallPrepareResult> {
  const form = new FormData()
  form.append('file', file)
  // 不要手写 Content-Type：须由浏览器/axios 带上 multipart boundary，否则服务端解析失败
  return http.post<SkillInstallPrepareResult>('/skills/import/prepare', form).then((r) => r.data)
}

export function prepareSkillCompose(body: SkillComposePrepareBody): Promise<SkillInstallPrepareResult> {
  return http.post<SkillInstallPrepareResult>('/skills/compose/prepare', body).then((r) => r.data)
}

export function confirmSkillInstall(
  draftId: string,
  overwrite = false,
  maxCapability?: string,
): Promise<SkillView> {
  return http
    .post<SkillView>(`/skills/install-drafts/${encodeURIComponent(draftId)}/confirm`, {
      overwrite,
      maxCapability,
    })
    .then((r) => r.data)
}

export function discardSkillInstall(draftId: string): Promise<void> {
  return http
    .delete(`/skills/install-drafts/${encodeURIComponent(draftId)}`)
    .then(() => undefined)
}
