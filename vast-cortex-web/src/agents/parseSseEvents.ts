export interface ParsedSseEvent {
  event: string
  data: string
}

/** 按 SSE 规范解析 event:/data: 行，空行触发一条事件 */
export class SseLineParser {
  private buffer = ''
  private currentEvent = ''
  private currentDataLines: string[] = []

  pushChunk(chunk: string): ParsedSseEvent[] {
    this.buffer += chunk
    const events: ParsedSseEvent[] = []
    let newlineIndex = this.buffer.indexOf('\n')
    while (newlineIndex >= 0) {
      let line = this.buffer.slice(0, newlineIndex)
      this.buffer = this.buffer.slice(newlineIndex + 1)
      if (line.endsWith('\r')) {
        line = line.slice(0, -1)
      }
      if (line === '') {
        const evt = this.flushEvent()
        if (evt != null) {
          events.push(evt)
        }
      } else if (line.startsWith('event:')) {
        this.currentEvent = line.slice(6).trim()
      } else if (line.startsWith('data:')) {
        this.currentDataLines.push(line.slice(5).trimStart())
      }
      newlineIndex = this.buffer.indexOf('\n')
    }
    return events
  }

  finish(): ParsedSseEvent[] {
    const events: ParsedSseEvent[] = []
    if (this.buffer.length > 0) {
      let line = this.buffer
      if (line.endsWith('\r')) {
        line = line.slice(0, -1)
      }
      if (line.startsWith('event:')) {
        this.currentEvent = line.slice(6).trim()
      } else if (line.startsWith('data:')) {
        this.currentDataLines.push(line.slice(5).trimStart())
      }
      this.buffer = ''
    }
    const evt = this.flushEvent()
    if (evt != null) {
      events.push(evt)
    }
    return events
  }

  private flushEvent(): ParsedSseEvent | null {
    if (this.currentEvent === '' && this.currentDataLines.length === 0) {
      return null
    }
    const eventName = this.currentEvent === '' ? 'message' : this.currentEvent
    const data = this.currentDataLines.join('\n')
    this.currentEvent = ''
    this.currentDataLines = []
    if (data === '') {
      return null
    }
    return { event: eventName, data }
  }
}
