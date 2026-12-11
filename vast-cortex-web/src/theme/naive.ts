import type { GlobalThemeOverrides } from 'naive-ui'
import {
  VAST_ACCENT_WASH,
  VAST_ACCENT_WASH_LG,
  VAST_ACCENT_WASH_MD,
  VAST_ACCENT_WASH_XL,
  VAST_COLOR_ACCENT,
  VAST_COLOR_ACCENT_HOVER,
  VAST_COLOR_ACCENT_PRESSED,
  VAST_COLOR_BG,
  VAST_COLOR_BORDER,
  VAST_COLOR_INFO,
  VAST_COLOR_MUTED,
  VAST_COLOR_SURFACE,
  VAST_COLOR_TEXT,
  VAST_COLOR_TEXT_STRONG,
} from '@/theme/tokens'

/** 与 styles.css --vc-radius-* 对齐（主色保持橙） */
const VC_RADIUS_CARD = '12px'
const VC_RADIUS_CONTROL = '10px'
const VC_RADIUS_PILL = '999px'

export const vastThemeOverrides: GlobalThemeOverrides = {
  common: {
    primaryColor: VAST_COLOR_ACCENT,
    primaryColorHover: VAST_COLOR_ACCENT_HOVER,
    primaryColorPressed: VAST_COLOR_ACCENT_PRESSED,
    primaryColorSuppl: VAST_COLOR_ACCENT,
    infoColor: VAST_COLOR_INFO,
    infoColorHover: '#3A5BC4',
    infoColorPressed: '#1E3A96',
    infoColorSuppl: VAST_COLOR_INFO,
    textColorBase: VAST_COLOR_TEXT,
    textColor1: VAST_COLOR_TEXT_STRONG,
    textColor2: VAST_COLOR_TEXT,
    textColor3: VAST_COLOR_MUTED,
    borderColor: VAST_COLOR_BORDER,
    bodyColor: VAST_COLOR_BG,
    cardColor: VAST_COLOR_SURFACE,
    modalColor: VAST_COLOR_SURFACE,
    popoverColor: VAST_COLOR_SURFACE,
    hoverColor: VAST_ACCENT_WASH_MD,
    pressedColor: VAST_ACCENT_WASH_XL,
    borderRadius: VC_RADIUS_CONTROL,
    fontFamily:
      '"Bahnschrift", "DIN Alternate", "Segoe UI", "Source Han Sans SC", "Noto Sans SC", sans-serif',
  },
  Button: {
    textColorPrimary: '#FFFFFF',
    textColorHoverPrimary: '#FFFFFF',
    textColorPressedPrimary: '#FFFFFF',
    textColorFocusPrimary: '#FFFFFF',
    borderRadiusMedium: VC_RADIUS_CONTROL,
    borderRadiusSmall: VC_RADIUS_CONTROL,
    borderRadiusLarge: VC_RADIUS_CONTROL,
  },
  Tag: {
    borderRadius: VC_RADIUS_PILL,
  },
  Input: {
    borderRadius: VC_RADIUS_CONTROL,
  },
  Card: {
    borderRadius: VC_RADIUS_CARD,
  },
  Menu: {
    itemTextColor: VAST_COLOR_TEXT,
    itemTextColorHover: VAST_COLOR_ACCENT,
    itemTextColorActive: VAST_COLOR_ACCENT,
    itemTextColorActiveHover: VAST_COLOR_ACCENT_HOVER,
    itemIconColor: VAST_COLOR_MUTED,
    itemIconColorHover: VAST_COLOR_ACCENT,
    itemIconColorActive: VAST_COLOR_ACCENT,
    itemColorActive: VAST_ACCENT_WASH_LG,
    itemColorActiveHover: VAST_ACCENT_WASH_XL,
    itemColorHover: VAST_ACCENT_WASH,
  },
}
