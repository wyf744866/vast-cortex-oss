import { NTooltip } from 'naive-ui'
import { h, type VNode } from 'vue'

function headerHelpIcon(label: string): VNode {
  return h(
    'span',
    {
      class: 'table-th-tip-icon',
      role: 'img',
      'aria-label': `${label}说明`,
      onClick: (event: MouseEvent) => {
        event.stopPropagation()
      },
    },
    [
      h(
        'svg',
        {
          class: 'table-th-tip-svg',
          viewBox: '0 0 16 16',
          fill: 'none',
          xmlns: 'http://www.w3.org/2000/svg',
        },
        [
          h('circle', {
            cx: '8',
            cy: '8',
            r: '6.5',
            stroke: 'currentColor',
            'stroke-width': '1.2',
          }),
          h('path', {
            d: 'M8 7.2V11',
            stroke: 'currentColor',
            'stroke-width': '1.2',
            'stroke-linecap': 'round',
          }),
          h('circle', {
            cx: '8',
            cy: '5.1',
            r: '0.55',
            fill: 'currentColor',
          }),
        ],
      ),
    ],
  )
}

/** 表头：列名 + 线框说明图标（仅图标触发 tooltip） */
export function tableHeaderTip(label: string, tip: string) {
  return () =>
    h('span', { class: 'table-th-tip' }, [
      h('span', { class: 'table-th-tip-label' }, label),
      h(
        NTooltip,
        { placement: 'top', style: { maxWidth: '360px' } },
        {
          trigger: () => headerHelpIcon(label),
          default: () => tip,
        },
      ),
    ])
}
