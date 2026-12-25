/** SSE 流内 error 事件在前端的可读文案 */
export function formatAgentStreamError(
  code: string | undefined,
  message: string | undefined,
): string {
  let errorCode = ''
  if (code != null && code !== '') {
    errorCode = code
  }
  let errorMessage = ''
  if (message != null && message !== '') {
    errorMessage = message
  }

  if (errorCode === 'aborted') {
    if (errorMessage !== '') {
      return errorMessage
    }
    return '已停止'
  }
  if (errorCode === 'exceed_max_iters') {
    return '超过最大迭代次数'
  }
  if (errorCode === 'all_tools_denied') {
    return '工具调用被拒绝'
  }
  if (errorCode === 'permission_asking') {
    return '有工具调用等待确认，请允许或拒绝后继续'
  }
  if (errorMessage.includes('paused for human-in-the-loop confirmation')) {
    return '有工具调用等待确认，请允许或拒绝后继续'
  }
  if (errorCode === 'sse_turn_timeout') {
    if (errorMessage !== '') {
      return errorMessage
    }
    return '对话超过时限，已终止'
  }
  if (errorCode === 'sse_idle_timeout') {
    if (errorMessage !== '') {
      return errorMessage
    }
    return '会话空闲超时，请重试'
  }
  if (errorCode === 'model_auth_failed') {
    if (errorMessage !== '') {
      return errorMessage
    }
    return '模型 API 认证失败，请检查已激活模型的 API Key 或 Token'
  }
  if (errorCode === 'sandbox_unavailable') {
    if (errorMessage !== '') {
      return errorMessage
    }
    return 'Docker 沙盒不可用，请确认 Docker 已启动且镜像已通过 docker load 导入'
  }

  if (errorMessage === 'all tool calls were denied') {
    return '工具调用被拒绝'
  }
  if (errorMessage.startsWith('agent exceeded max iterations')) {
    return '超过最大迭代次数'
  }
  if (errorMessage === 'agent stream failed') {
    return 'Agent 会话失败，请稍后重试'
  }
  if (errorCode === 'not_found' && errorMessage.startsWith('agent not found')) {
    return '该 Agent 已不存在，无法继续对话'
  }
  if (errorMessage !== '') {
    return errorMessage
  }
  return 'Agent 会话失败，请稍后重试'
}
