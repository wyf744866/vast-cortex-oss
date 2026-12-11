import http from '@/api/http'
import { MODEL_TEST_TIMEOUT_MS } from '@/constants'
import type {
  LlmModel,
  ModelCreateBody,
  ModelUpdateBody,
} from '@/types/admin'

export function listModels(type?: string): Promise<LlmModel[]> {
  return http
    .get<LlmModel[]>('/models', { params: type ? { type } : undefined })
    .then((r) => r.data)
}

export function getModel(id: string, type?: string): Promise<LlmModel> {
  return http
    .get<LlmModel>(`/models/${encodeURIComponent(id)}`, {
      params: type ? { type } : undefined,
    })
    .then((r) => r.data)
}

export function createModel(body: ModelCreateBody): Promise<LlmModel> {
  return http.post<LlmModel>('/models', body).then((r) => r.data)
}

export function updateModel(
  id: string,
  body: ModelUpdateBody,
  type?: string,
): Promise<LlmModel> {
  return http
    .put<LlmModel>(`/models/${encodeURIComponent(id)}`, body, {
      params: type ? { type } : undefined,
    })
    .then((r) => r.data)
}

export function deleteModel(id: string, type?: string): Promise<void> {
  return http
    .delete(`/models/${encodeURIComponent(id)}`, {
      params: type ? { type } : undefined,
    })
    .then(() => undefined)
}

/** 对齐 ModelAdminController.test 响应 */
export interface ModelTestResult {
  modelId: string
  status: string
  probeStatus?: string
  message?: string
  lastProbeAt?: string
}

export function testModel(id: string, type?: string): Promise<ModelTestResult> {
  return http
    .post<ModelTestResult>(`/models/${encodeURIComponent(id)}/test`, null, {
      params: type ? { type } : undefined,
      timeout: MODEL_TEST_TIMEOUT_MS,
    })
    .then((r) => r.data)
}
