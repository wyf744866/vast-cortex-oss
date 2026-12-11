/**
 * 复制文本到剪贴板（内网 http://IP 友好）。
 * <p>
 * localhost / HTTPS：可用 Clipboard API。
 * 非安全上下文：必须在用户点击的<strong>同步</strong>调用栈内调用 {@link copyTextSync}，
 * 经 copy 事件写入，避免 Modal 选区干扰，也避免 async 丢失用户手势。
 */

/** 通过 copy 事件写入，不依赖「当前选区内容」是否正确。 */
function copyViaClipboardEvent(text: string): boolean {
  let written = false
  const onCopy = (event: ClipboardEvent): void => {
    const data = event.clipboardData
    if (data == null) {
      return
    }
    data.setData('text/plain', text)
    event.preventDefault()
    written = true
  }
  document.addEventListener('copy', onCopy)
  try {
    const triggered = document.execCommand('copy')
    return triggered && written
  } finally {
    document.removeEventListener('copy', onCopy)
  }
}

/** textarea 选区回退（部分环境 execCommand 需要先有选区才会触发 copy）。 */
function copyViaTextarea(text: string): boolean {
  const ta = document.createElement('textarea')
  ta.value = text
  ta.setAttribute('autocomplete', 'off')
  ta.setAttribute('autocorrect', 'off')
  ta.setAttribute('autocapitalize', 'off')
  ta.setAttribute('spellcheck', 'false')
  ta.style.cssText =
    'position:fixed;top:0;left:0;width:1px;height:1px;padding:0;border:0;outline:none;box-shadow:none;opacity:0;z-index:2147483647;'
  document.body.appendChild(ta)

  const previous = document.activeElement instanceof HTMLElement ? document.activeElement : null
  let ok = false
  try {
    ta.focus({ preventScroll: true })
    ta.select()
    ta.setSelectionRange(0, ta.value.length)
    // 再挂一次 copy 监听，防止复制到 Modal 内错误选区
    ok = copyViaClipboardEvent(text)
    if (!ok) {
      ok = document.execCommand('copy')
    }
  } finally {
    document.body.removeChild(ta)
    if (previous != null) {
      previous.focus({ preventScroll: true })
    }
  }
  return ok
}

/**
 * 同步复制。必须在 click / mousedown 等用户手势回调里直接调用（不要先 await）。
 */
export function copyTextSync(text: string): boolean {
  if (text === '') {
    return false
  }
  if (copyViaClipboardEvent(text)) {
    return true
  }
  return copyViaTextarea(text)
}

/**
 * 安全上下文优先 Clipboard API；失败或非安全上下文再走 {@link copyTextSync}。
 * 注意：非安全上下文请优先直接调 {@link copyTextSync}，避免 async 边界吞掉手势。
 */
export async function copyText(text: string): Promise<boolean> {
  if (text === '') {
    return false
  }
  if (typeof window !== 'undefined'
    && window.isSecureContext
    && navigator.clipboard
    && typeof navigator.clipboard.writeText === 'function') {
    try {
      await navigator.clipboard.writeText(text)
      return true
    } catch {
      // fall through
    }
  }
  return copyTextSync(text)
}
