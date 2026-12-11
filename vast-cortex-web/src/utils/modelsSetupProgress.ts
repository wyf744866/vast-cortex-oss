import type { LlmProviderItem } from '@/api/providers'
import type { SystemModelAssignment } from '@/api/systemModels'
import type { LlmModel } from '@/types/admin'
import { isBuiltinProvider } from '@/constants/providerIcons'
import { SYSTEM_CHAT_ALIAS } from '@/utils/systemModelLabels'

export interface ModelsSetupStep {
  id: 'provider' | 'chat-model' | 'system-chat'
  label: string
  done: boolean
}

export interface ModelsSetupProgress {
  steps: ModelsSetupStep[]
  completedCount: number
  totalCount: number
  allDone: boolean
}

/**
 * 「添加供应商」：存在自定义供应商，或任一供应商已配置 Key（列表脱敏 **** 也算已配置）。
 * 仅有未配 Key 的内置行不算完成，避免启动种子后引导永久打勾。
 */
export function hasConfiguredProvider(providers: LlmProviderItem[]): boolean {
  for (const p of providers) {
    const hasKey = p.apiKey != null && p.apiKey !== ''
    if (!isBuiltinProvider(p.templateId) || hasKey) {
      return true
    }
  }
  return false
}

export function computeModelsSetupProgress(input: {
  providers: LlmProviderItem[]
  models: LlmModel[]
  assignments: SystemModelAssignment[]
}): ModelsSetupProgress {
  let hasChatModel = false
  for (const m of input.models) {
    if (m.modelType === 'chat' && m.enabled !== false) {
      hasChatModel = true
      break
    }
  }
  let systemChatBound = false
  for (const a of input.assignments) {
    if (a.alias === SYSTEM_CHAT_ALIAS && a.modelId != null && a.modelId !== '') {
      systemChatBound = true
      break
    }
  }
  const steps: ModelsSetupStep[] = [
    { id: 'provider', label: '添加供应商', done: hasConfiguredProvider(input.providers) },
    { id: 'chat-model', label: '登记对话模型', done: hasChatModel },
    { id: 'system-chat', label: '指定系统对话模型', done: systemChatBound },
  ]
  let completedCount = 0
  for (const s of steps) {
    if (s.done) {
      completedCount += 1
    }
  }
  return {
    steps,
    completedCount,
    totalCount: steps.length,
    allDone: completedCount === steps.length,
  }
}

/** 优先：拥有启用 chat 模型的供应商；否则第一个供应商 */
export function pickProviderToExpand(
  providers: LlmProviderItem[],
  models: LlmModel[],
): string | null {
  if (providers.length === 0) {
    return null
  }
  for (const p of providers) {
    for (const m of models) {
      if (m.providerId === p.id && m.modelType === 'chat' && m.enabled !== false) {
        return p.id
      }
    }
  }
  return providers[0]?.id ?? null
}
