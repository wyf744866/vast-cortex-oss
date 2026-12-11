import deepseekIcon from '@/assets/providers/deepseek.svg'
import glmIcon from '@/assets/providers/glm.svg'
import kimiIcon from '@/assets/providers/kimi.svg'
import minimaxIcon from '@/assets/providers/minimax.svg'

/** 内置模板 ID → 仓内静态图标（不走外网 CDN）。 */
const BUILTIN_PROVIDER_ICONS: Record<string, string> = {
  deepseek: deepseekIcon,
  glm: glmIcon,
  kimi: kimiIcon,
  minimax: minimaxIcon,
}

export function isBuiltinProvider(templateId: string | null | undefined): boolean {
  return templateId != null && templateId.trim() !== ''
}

export function builtinProviderIcon(templateId: string | null | undefined): string | null {
  if (!isBuiltinProvider(templateId)) {
    return null
  }
  const key = templateId!.trim().toLowerCase()
  return BUILTIN_PROVIDER_ICONS[key] ?? null
}

/** 自定义供应商 / 内置缺图标时的字母兜底：取名称首字符。 */
export function providerInitial(name: string | null | undefined): string {
  const trimmed = (name ?? '').trim()
  if (trimmed === '') {
    return '?'
  }
  return trimmed.charAt(0).toUpperCase()
}
