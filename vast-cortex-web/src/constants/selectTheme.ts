import type { SelectProps } from 'naive-ui'

/** 模型下拉的统一视觉：灰底、无边框、橙色聚焦环（系统模型卡与项目覆盖编辑器共用）。 */
export const MODEL_SELECT_THEME: NonNullable<SelectProps['themeOverrides']> = {
  peers: {
    InternalSelection: {
      heightMedium: '40px',
      borderRadius: '10px',
      fontSizeMedium: '13px',
      color: '#f3f4f6',
      colorActive: '#ffffff',
      colorDisabled: '#f3f4f6',
      textColor: '#333333',
      textColorDisabled: '#8b909a',
      placeholderColor: '#a0a5ae',
      placeholderColorDisabled: '#a0a5ae',
      border: '1px solid transparent',
      borderHover: '1px solid #d5d7db',
      borderActive: '1px solid #ef7f1e',
      borderFocus: '1px solid #ef7f1e',
      boxShadowActive: '0 0 0 3px rgba(239, 127, 30, 0.14)',
      boxShadowFocus: '0 0 0 3px rgba(239, 127, 30, 0.14)',
      paddingSingle: '0 12px',
      caretColor: '#8b909a',
      arrowColor: '#8b909a',
      arrowColorDisabled: '#c0c4cc',
    },
  },
}
