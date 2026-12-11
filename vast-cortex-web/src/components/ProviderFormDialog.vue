<script setup lang="ts">
import type { LlmProviderItem, LlmProviderWriteBody } from '@/api/providers'
import { isBuiltinProvider } from '@/constants/providerIcons'
import {
  PROVIDER_API_KEY_KEEP_PLACEHOLDER,
  PROVIDER_API_KEY_OPTIONAL_PLACEHOLDER,
  apiKeyForWrite,
  hasConfiguredSecret,
} from '@/utils/secretWrite'
import type { FormInst, FormItemRule, FormRules } from 'naive-ui'
import { NButton, NCollapse, NCollapseItem, NForm, NFormItem, NInput, NModal, NTag } from 'naive-ui'
import { computed, nextTick, reactive, ref, watch } from 'vue'

const props = defineProps<{
  show: boolean
  mode: 'create' | 'edit'
  provider: LlmProviderItem | null
}>()

const emit = defineEmits<{
  'update:show': [boolean]
  submit: [body: LlmProviderWriteBody]
}>()

const formRef = ref<FormInst | null>(null)
/** 新建默认展开；编辑时有已配请求头才展开 */
const advancedExpanded = ref<string[]>(['advanced'])
const form = reactive({
  name: '',
  baseUrl: '',
  apiKey: '',
  headersText: '',
})

function requiredTrimmed(message: string): FormItemRule {
  return {
    required: true,
    trigger: ['blur', 'input'],
    validator(_rule, value: unknown) {
      if (typeof value !== 'string' || value.trim() === '') {
        return new Error(message)
      }
      return true
    },
  }
}

const rules: FormRules = {
  name: [requiredTrimmed('请填写名称')],
  baseUrl: [requiredTrimmed('请填写 Base URL')],
  headersText: [
    {
      trigger: ['blur', 'input'],
      validator(_rule, value: unknown) {
        if (typeof value !== 'string') {
          return new Error('请求头须为 JSON 对象')
        }
        const trimmed = value.trim()
        if (trimmed === '') {
          return true
        }
        try {
          const parsed: unknown = JSON.parse(trimmed)
          if (parsed === null || typeof parsed !== 'object' || Array.isArray(parsed)) {
            return new Error('请求头须为 JSON 对象，例如 {"User-ID":"xxx"}')
          }
          for (const [k, v] of Object.entries(parsed as Record<string, unknown>)) {
            if (typeof k !== 'string' || k.trim() === '') {
              return new Error('请求头键名不能为空')
            }
            if (typeof v !== 'string') {
              return new Error(`请求头 ${k} 的值须为字符串`)
            }
          }
          return true
        } catch {
          return new Error('请求头 JSON 格式无效')
        }
      },
    },
  ],
}

const builtin = computed(
  () => props.mode === 'edit' && isBuiltinProvider(props.provider?.templateId),
)
const title = computed(() => {
  if (props.mode === 'edit') {
    return builtin.value ? '编辑内置供应商' : '编辑供应商'
  }
  return '新建供应商'
})
const apiKeyPlaceholder = computed(() => {
  if (props.mode === 'edit' && hasConfiguredSecret(props.provider?.apiKey)) {
    return PROVIDER_API_KEY_KEEP_PLACEHOLDER
  }
  return PROVIDER_API_KEY_OPTIONAL_PLACEHOLDER
})

function formatHeadersText(headers: Record<string, string> | null | undefined): string {
  if (headers == null || Object.keys(headers).length === 0) {
    return ''
  }
  return JSON.stringify(headers, null, 2)
}

function parseHeadersText(text: string): Record<string, string> {
  const trimmed = text.trim()
  if (trimmed === '') {
    return {}
  }
  const parsed: unknown = JSON.parse(trimmed)
  return parsed as Record<string, string>
}

watch(
  () => props.show,
  (open) => {
    if (!open) {
      return
    }
    if (props.mode === 'edit' && props.provider != null) {
      form.name = props.provider.name ?? ''
      form.baseUrl = props.provider.baseUrl ?? ''
      form.headersText = formatHeadersText(props.provider.headers)
      advancedExpanded.value = form.headersText.trim() !== '' ? ['advanced'] : []
    } else {
      form.name = ''
      form.baseUrl = ''
      form.headersText = ''
      advancedExpanded.value = ['advanced']
    }
    form.apiKey = ''
    void nextTick(() => {
      formRef.value?.restoreValidation()
    })
  },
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
  const body: LlmProviderWriteBody = {
    name: form.name.trim(),
    baseUrl: form.baseUrl.trim(),
    headers: parseHeadersText(form.headersText),
  }
  const apiKey = apiKeyForWrite(form.apiKey)
  if (apiKey != null) {
    body.apiKey = apiKey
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
    @update:show="(value: boolean) => emit('update:show', value)"
  >
    <div v-if="builtin" class="builtin-hint">
      <NTag size="small" type="info" :bordered="false">内置模板</NTag>
      <span>方言随模板固定，无需选择。</span>
    </div>
    <NForm
      ref="formRef"
      :model="form"
      :rules="rules"
      label-placement="left"
      label-width="100"
      require-mark-placement="left"
    >
      <NFormItem label="名称" path="name" required>
        <NInput v-model:value="form.name" placeholder="供应商名称" />
      </NFormItem>
      <NFormItem label="Base URL" path="baseUrl" required>
        <NInput v-model:value="form.baseUrl" placeholder="https://api.example.com" />
      </NFormItem>
      <NFormItem label="API Key" path="apiKey">
        <NInput
          v-model:value="form.apiKey"
          type="password"
          show-password-on="click"
          :placeholder="apiKeyPlaceholder"
        />
      </NFormItem>
      <NCollapse
        v-model:expanded-names="advancedExpanded"
        display-directive="show"
        arrow-placement="right"
        class="advanced-collapse"
      >
        <NCollapseItem name="advanced">
          <template #header>
            <span class="advanced-title">高级配置</span>
            <span class="advanced-hint">可选</span>
          </template>
          <NFormItem label="请求头" path="headersText" :show-feedback="true">
            <div class="headers-field">
              <NInput
                v-model:value="form.headersText"
                type="textarea"
                :rows="4"
                placeholder='例如 {"User-ID":"xxx"}'
              />
              <p class="headers-help">
                上游网关要求的静态 HTTP 头。敏感键读回为 ****，编辑时保留掩码即可，不会改掉库里的原值。
              </p>
            </div>
          </NFormItem>
        </NCollapseItem>
      </NCollapse>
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
.builtin-hint {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
  color: var(--vc-text);
  font-size: 13px;
}
.dialog-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
.advanced-collapse {
  margin-top: 4px;
  border-top: 1px solid #eceef2;
  padding-top: 4px;
}
.advanced-collapse :deep(.n-collapse-item) {
  border: none !important;
  margin: 0;
}
.advanced-collapse :deep(.n-collapse-item__header) {
  padding: 10px 0;
  font-size: 13px;
  font-weight: 500;
  color: #43485b;
}
.advanced-collapse :deep(.n-collapse-item__header-main) {
  display: flex;
  align-items: center;
  gap: 8px;
}
.advanced-collapse :deep(.n-collapse-item__content-inner) {
  padding: 4px 0 0;
}
.advanced-title {
  letter-spacing: 0.02em;
}
.advanced-hint {
  font-size: 12px;
  font-weight: 400;
  color: #747480;
  background: #f5f6f8;
  border-radius: 4px;
  padding: 1px 6px;
  line-height: 1.4;
}
.headers-field {
  width: 100%;
}
.headers-help {
  margin: 6px 0 0;
  font-size: 12px;
  color: #747480;
  line-height: 1.5;
}
</style>
