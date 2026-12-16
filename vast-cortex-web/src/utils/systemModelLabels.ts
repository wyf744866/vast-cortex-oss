import type { SystemModelAssignment } from '@/api/systemModels'

export const SYSTEM_CHAT_ALIAS = 'default'
export const SYSTEM_EMBEDDING_ALIAS = 'embedding'
export const SYSTEM_OCR_ALIAS = 'ocr'

export function systemRoleTitle(row: SystemModelAssignment): string {
  if (row.kind === 'embedding') {
    return '系统 Embedding'
  }
  if (row.kind === 'rerank') {
    return '系统 Rerank'
  }
  if (row.kind === 'ocr') {
    return '系统 OCR'
  }
  if (row.kind === 'chat' && row.requiresVision) {
    return '系统多模态模型'
  }
  if (row.kind === 'chat' && row.reserved) {
    return '系统对话模型'
  }
  if (row.description != null && row.description.trim() !== '') {
    return row.description.trim()
  }
  return '场景模型'
}

export function multimodalYesNo(vision: boolean): string {
  return vision ? '是' : '否'
}

export function multimodalRequiredTag(): string {
  return '须多模态'
}
