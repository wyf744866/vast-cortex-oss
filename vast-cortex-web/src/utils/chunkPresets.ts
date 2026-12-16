import type { RagChunkPreset } from '@/types/admin'
import type { SelectOption } from 'naive-ui'

/** 缺省分块预设，与后端缺键回落一致。 */
export const CHUNK_PRESET_GENERAL = 'general'

/** 依赖系统 Embedding 的分块预设。 */
export const CHUNK_PRESET_SEMANTIC = 'semantic'

/** 保存预设后的操作提示。 */
export const CHUNK_PRESET_REINDEX_HINT =
  '分块预设已保存。已入库的文件不会自动重切，请在文件列表中执行「入库待处理」或「全部重新入库」。'

export function chunkPresetSelectOptions(
  presets: RagChunkPreset[],
  semanticDisabled: boolean,
): SelectOption[] {
  const options: SelectOption[] = []
  for (const preset of presets) {
    options.push({
      label: preset.displayName,
      value: preset.id,
      disabled: semanticDisabled && preset.id === CHUNK_PRESET_SEMANTIC,
    })
  }
  return options
}
