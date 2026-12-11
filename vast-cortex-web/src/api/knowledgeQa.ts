import http from '@/api/http'

export interface KnowledgeQaScope {
  autoManaged: boolean
  corpora: string[]
}

/** 对齐后端 KnowledgeQaScopeResponse（扁平字段） */
export interface KnowledgeQaScopeView {
  autoManaged: boolean
  corpora: string[]
  defaulted: boolean
  effectiveCorpora: string[]
}

export function getKnowledgeQaScope(): Promise<KnowledgeQaScopeView> {
  return http.get<KnowledgeQaScopeView>('/knowledge-qa/scope').then((r) => r.data)
}

export function saveKnowledgeQaScope(scope: KnowledgeQaScope): Promise<KnowledgeQaScopeView> {
  return http.put<KnowledgeQaScopeView>('/knowledge-qa/scope', scope).then((r) => r.data)
}
