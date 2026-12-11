import DOMPurify from 'dompurify'
import { shallowRef } from 'vue'
import MarkdownIt from 'markdown-it'

/**
 * 助手正文 Markdown 渲染管线：markdown-it 渲染 → DOMPurify 消毒 → 安全 HTML。
 * 模型输出不可信，MUST NOT 未经消毒直接 v-html。
 */

type Hljs = typeof import('./highlight').default

const md = new MarkdownIt({
  html: false,
  linkify: true,
  breaks: true,
})

let hljs: Hljs | null = null

/** highlight.js 子集加载完成后置 true；组件依赖它对历史消息做一次重渲染 */
export const highlightReady = shallowRef(false)

void import('./highlight')
  .then((mod) => {
    hljs = mod.default
    highlightReady.value = true
  })
  .catch(() => {
    // 高亮是增强能力，加载失败静默降级为无高亮渲染
  })

function escapeHtml(value: string): string {
  return md.utils.escapeHtml(value)
}

md.renderer.rules.fence = (tokens, idx) => {
  const token = tokens[idx]
  const info = (token.info ?? '').trim()
  const lang = (info.length > 0 ? info.split(/\s+/)[0] : '').toLowerCase()
  let body: string
  if (hljs != null && lang !== '' && hljs.getLanguage(lang) != null) {
    body = hljs.highlight(token.content, { language: lang, ignoreIllegals: true }).value
  } else {
    body = escapeHtml(token.content)
  }
  const label = lang || 'text'
  return (
    '<div class="md-code">' +
    '<div class="md-code-bar">' +
    `<span class="md-code-lang">${escapeHtml(label)}</span>` +
    '<button type="button" class="md-code-copy">复制</button>' +
    '</div>' +
    `<pre><code class="hljs">${body}</code></pre>` +
    '</div>'
  )
}

/** 外链新窗口打开（消毒后追加属性，需在 ALLOW 属性中放行 target） */
DOMPurify.addHook('afterSanitizeAttributes', (node) => {
  if (node.tagName === 'A') {
    node.setAttribute('target', '_blank')
    node.setAttribute('rel', 'noopener noreferrer')
  }
})

/**
 * 渲染助手正文。解析异常时降级为转义纯文本（不白屏）。
 */
export function renderAssistantMarkdown(content: string): string {
  if (content.trim() === '') {
    return ''
  }
  try {
    const raw = md.render(content)
    return DOMPurify.sanitize(raw, {
      ADD_ATTR: ['target'],
    })
  } catch {
    return `<p>${escapeHtml(content)}</p>`
  }
}
