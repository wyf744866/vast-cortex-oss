<script setup lang="ts">
import type { LlmModel, ModelCreateBody, ModelUpdateBody } from '@/types/admin'
import type { LlmProviderItem } from '@/api/providers'
import { useSystemModels } from '@/composables/useSystemModels'
import { VAST_COLOR_MUTED } from '@/theme/tokens'
import {
  MODEL_API_KEY_HINT,
  MODEL_API_KEY_KEEP_PLACEHOLDER,
  PROVIDER_API_KEY_OPTIONAL_PLACEHOLDER,
  apiKeyForWrite,
  hasConfiguredSecret,
} from '@/utils/secretWrite'
import type { FormInst, FormItemRule, FormRules } from 'naive-ui'
import { NButton, NForm, NFormItem, NInput, NInputNumber, NModal, NSelect, NSwitch } from 'naive-ui'
import { computed, nextTick, reactive, ref, watch } from 'vue'

const props = defineProps<{
  show: boolean
  mode: 'create' | 'edit'
  model: LlmModel | null
  providers: LlmProviderItem[]
  defaultProviderId?: string
}>()

const emit = defineEmits<{
  'update:show': [boolean]
  submit: [body: ModelCreateBody | ModelUpdateBody]
}>()

const formRef = ref<FormInst | null>(null)

const form = reactive({
  name: '',
  modelType: 'chat',
  providerId: '',
  pathStyle: 'auto',
  ocrStyle: 'openai',
  multipartField: 'file',
  model: '',
  temperature: 0 as number | null,
  dimensions: null as number | null,
  contextWindowTokens: null as number | null,
  vision: false,
  enabled: true,
  apiKey: '',
  useOwnApiKey: false,
})
const hadOwnApiKey = ref(false)

function requiredTrimmed(message: string): FormItemRule {
  return {
    required: true,
    trigger: ['blur', 'input', 'change'],
    validator(_rule, value: unknown) {
      if (typeof value !== 'string' || value.trim() === '') {
        return new Error(message)
      }
      return true
    },
  }
}

const rules = computed<FormRules>(() => {
  const result: FormRules = {
    name: [requiredTrimmed('请填写名称')],
    providerId: [requiredTrimmed('请选择供应商')],
  }
  if (props.mode !== 'edit') {
    result.model = [requiredTrimmed('请填写 Model')]
  }
  return result
})

watch(
  () => props.show,
  (open) => {
    if (!open) {
      return
    }
    if (props.mode === 'edit' && props.model != null) {
      form.name = props.model.name ?? ''
      form.modelType = props.model.modelType
      form.providerId = props.model.providerId ?? ''
      form.pathStyle =
        props.model.pathStyle === 'plain' || props.model.pathStyle === 'absolute'
          ? props.model.pathStyle
          : 'auto'
      form.ocrStyle = props.model.ocrStyle === 'multipart' ? 'multipart' : 'openai'
      form.multipartField =
        props.model.multipartField != null && props.model.multipartField.trim() !== ''
          ? props.model.multipartField
          : 'file'
      form.model = props.model.model ?? ''
      form.temperature = props.model.temperature ?? 0
      form.dimensions = props.model.dimensions ?? null
      form.contextWindowTokens = props.model.contextWindowTokens ?? null
      form.vision = props.model.vision === true
      form.enabled = props.model.enabled !== false
      hadOwnApiKey.value = hasConfiguredSecret(props.model.apiKey)
      form.useOwnApiKey = hadOwnApiKey.value
      form.apiKey = ''
    } else {
      form.name = ''
      form.modelType = 'chat'
      form.providerId =
        props.defaultProviderId != null &&
        props.providers.some((provider) => provider.id === props.defaultProviderId)
          ? props.defaultProviderId
          : (props.providers[0]?.id ?? '')
      form.pathStyle = 'auto'
      form.ocrStyle = 'openai'
      form.multipartField = 'file'
      form.model = ''
      form.temperature = 0
      form.dimensions = null
      form.contextWindowTokens = null
      form.vision = false
      form.enabled = true
      hadOwnApiKey.value = false
      form.useOwnApiKey = false
      form.apiKey = ''
    }
    void nextTick(() => {
      formRef.value?.restoreValidation()
    })
  },
)

const title = computed(() => (props.mode === 'create' ? '新建模型' : '编辑模型'))
const isChat = computed(() => form.modelType === 'chat')
const isEmbedding = computed(() => form.modelType === 'embedding')
const isOcr = computed(() => form.modelType === 'ocr')
const typeDisabled = computed(() => props.mode === 'edit')
const systemModels = useSystemModels()
const dimensionsDisabled = computed(() => {
  if (props.mode !== 'edit' || props.model == null || props.model.modelType !== 'embedding') {
    return false
  }
  return systemModels.aliasModelId('embedding') === props.model.id
})

const typeOptions = [
  { label: 'chat', value: 'chat' },
  { label: 'embedding', value: 'embedding' },
  { label: 'rerank', value: 'rerank' },
  { label: 'ocr', value: 'ocr' },
]
const pathStyleOptions = [
  { label: '标准格式', value: 'auto' },
  { label: '直连格式', value: 'plain' },
  { label: '完整端点', value: 'absolute' },
]
const ocrStyleOptions = [
  { label: 'OpenAI 兼容模式', value: 'openai' },
  { label: 'multipart文件模式', value: 'multipart' },
]
const pathStyleHint = computed(() => {
  if (form.pathStyle === 'plain') {
    return '地址后不加 /v1，再拼 /embeddings 或 /chat/completions 等'
  }
  if (form.pathStyle === 'absolute') {
    return '供应商地址填含 path 的完整 POST URL（如 …/v1/conmon-embeddings），不再拼接'
  }
  return '地址后自动加 /v1，OpenAI、DeepSeek 等云服务'
})
const ocrStyleHint = computed(() => {
  if (form.ocrStyle === 'multipart') {
    return '供应商地址填完整 invoke URL；中枢将 OpenAI 多模态请求转成 multipart 上传'
  }
  return '供应商地址填兼容根（如 http://host:8000），中枢拼 /v1/chat/completions'
})
const providerOptions = computed(() =>
  props.providers.map((item) => ({
    label: `${item.name} · ${item.baseUrl}`,
    value: item.id,
  })),
)

function close(): void {
  emit('update:show', false)
}

async function onSubmit(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  if (props.mode === 'create') {
    const body: ModelCreateBody = {
      name: form.name.trim(),
      modelType: form.modelType,
      providerId: form.providerId,
      model: form.model.trim(),
      enabled: form.enabled,
    }
    if (isOcr.value) {
      body.ocrStyle = form.ocrStyle
      if (form.ocrStyle === 'multipart') {
        body.multipartField = form.multipartField.trim() || 'file'
      }
    } else {
      body.pathStyle = form.pathStyle
    }
    if (isChat.value) {
      body.temperature = form.temperature ?? 0
      body.vision = form.vision
      if (form.contextWindowTokens != null && form.contextWindowTokens > 0) {
        body.contextWindowTokens = form.contextWindowTokens
      }
    } else if (isEmbedding.value && form.dimensions != null) {
      body.dimensions = form.dimensions
    }
    if (form.useOwnApiKey) {
      const apiKey = apiKeyForWrite(form.apiKey)
      if (apiKey != null) {
        body.apiKey = apiKey
      }
    }
    emit('submit', body)
    return
  }
  const body: ModelUpdateBody = {
    name: form.name.trim(),
    providerId: form.providerId,
    model: form.model.trim() === '' ? undefined : form.model.trim(),
    enabled: form.enabled,
  }
  if (isOcr.value) {
    body.ocrStyle = form.ocrStyle
    if (form.ocrStyle === 'multipart') {
      body.multipartField = form.multipartField.trim() || 'file'
    }
  } else {
    body.pathStyle = form.pathStyle
  }
  if (isChat.value) {
    if (form.temperature != null) {
      body.temperature = form.temperature
    }
    body.vision = form.vision
    // 编辑态始终提交：有值写入，空/0 清除元数据
    body.contextWindowTokens =
      form.contextWindowTokens != null && form.contextWindowTokens > 0
        ? form.contextWindowTokens
        : 0
  } else if (isEmbedding.value && !dimensionsDisabled.value && form.dimensions != null) {
    body.dimensions = form.dimensions
  }
  if (!form.useOwnApiKey) {
    if (hadOwnApiKey.value) {
      body.clearApiKeyOverride = true
    }
  } else {
    const apiKey = apiKeyForWrite(form.apiKey)
    if (apiKey != null) {
      body.apiKey = apiKey
    }
  }
  emit('submit', body)
}
</script>

<template>
  <NModal
    :show="show"
    preset="card"
    :title="title"
    style="width: 560px; max-width: 92vw"
    @update:show="(v: boolean) => emit('update:show', v)"
  >
    <NForm
      ref="formRef"
      :model="form"
      :rules="rules"
      label-placement="left"
      label-width="100"
      require-mark-placement="left"
    >
      <NFormItem label="名称" path="name" required>
        <NInput v-model:value="form.name" placeholder="展示名称" />
      </NFormItem>
      <NFormItem label="类型" path="modelType">
        <NSelect v-model:value="form.modelType" :options="typeOptions" :disabled="typeDisabled" />
      </NFormItem>
      <NFormItem label="供应商" path="providerId" required>
        <NSelect v-model:value="form.providerId" :options="providerOptions" placeholder="先登记供应商" />
      </NFormItem>
      <NFormItem label="独立 API Key" path="useOwnApiKey">
        <NSwitch v-model:value="form.useOwnApiKey" />
      </NFormItem>
      <NFormItem v-if="form.useOwnApiKey" label="API Key" path="apiKey">
        <div style="width: 100%">
          <NInput
            v-model:value="form.apiKey"
            type="password"
            show-password-on="click"
            :placeholder="hadOwnApiKey ? MODEL_API_KEY_KEEP_PLACEHOLDER : PROVIDER_API_KEY_OPTIONAL_PLACEHOLDER"
          />
          <div :style="`font-size: 12px; color: ${VAST_COLOR_MUTED}; line-height: 1.5; padding-top: 4px`">
            {{ MODEL_API_KEY_HINT }}
          </div>
        </div>
      </NFormItem>
      <NFormItem v-if="!isOcr" label="接口风格" path="pathStyle">
        <div style="width: 100%">
          <NSelect v-model:value="form.pathStyle" :options="pathStyleOptions" />
          <div :style="`font-size: 12px; color: ${VAST_COLOR_MUTED}; line-height: 1.5; padding-top: 4px`">
            {{ pathStyleHint }}
          </div>
        </div>
      </NFormItem>
      <NFormItem v-if="isOcr" label="接口风格" path="ocrStyle">
        <div style="width: 100%">
          <NSelect v-model:value="form.ocrStyle" :options="ocrStyleOptions" />
          <div :style="`font-size: 12px; color: ${VAST_COLOR_MUTED}; line-height: 1.5; padding-top: 4px`">
            {{ ocrStyleHint }}
          </div>
        </div>
      </NFormItem>
      <NFormItem v-if="isOcr && form.ocrStyle === 'multipart'" label="表单字段" path="multipartField">
        <NInput v-model:value="form.multipartField" placeholder="file" />
      </NFormItem>
      <NFormItem label="Model" path="model" :required="mode === 'create'">
        <NInput v-model:value="form.model" placeholder="gpt-4o-mini" />
      </NFormItem>
      <NFormItem v-if="isChat" label="多模态" path="vision">
        <NSwitch v-model:value="form.vision" />
      </NFormItem>
      <NFormItem label="启用" path="enabled">
        <NSwitch v-model:value="form.enabled" />
      </NFormItem>
      <NFormItem v-if="isChat" label="温度参数" path="temperature">
        <NInputNumber v-model:value="form.temperature" :min="0" :max="2" :step="0.1" style="width: 100%" />
      </NFormItem>
      <NFormItem v-if="isChat" label="上下文窗口" path="contextWindowTokens">
        <div style="width: 100%">
          <NInputNumber
            v-model:value="form.contextWindowTokens"
            :min="1"
            :max="10000000"
            :show-button="false"
            placeholder="可选，单位 token"
            style="width: 100%"
          />
          <div :style="`font-size: 12px; color: ${VAST_COLOR_MUTED}; line-height: 1.5; padding-top: 4px`">
            总上下文窗口（input+output）。留空则按模型名查内置表，仍未知时压缩走框架兜底。
          </div>
        </div>
      </NFormItem>
      <NFormItem v-if="isEmbedding" label="Dimensions" path="dimensions">
        <NInputNumber
          v-model:value="form.dimensions"
          :min="1"
          :disabled="dimensionsDisabled"
          placeholder="可空"
          style="width: 100%"
        />
      </NFormItem>
    </NForm>
    <template #footer>
      <div class="dialog-actions">
        <NButton @click="close">取消</NButton>
        <NButton type="primary" @click="onSubmit">保存</NButton>
      </div>
    </template>
  </NModal>
</template>

<style scoped>
.dialog-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
