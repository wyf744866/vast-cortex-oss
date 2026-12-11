<script setup lang="ts">
import type { RagCorpusCreateBody } from '@/types/admin'
import type { FormInst, FormItemRule, FormRules } from 'naive-ui'
import { NButton, NForm, NFormItem, NInput, NInputNumber, NModal } from 'naive-ui'
import { nextTick, reactive, ref, watch } from 'vue'

const CORPUS_KEY_PATTERN = /^[a-z][a-z0-9_]*$/
const DEFAULT_CORPUS_TOP_K = 5

const props = defineProps<{
  show: boolean
}>()

const emit = defineEmits<{
  'update:show': [boolean]
  submit: [body: RagCorpusCreateBody]
}>()

const formRef = ref<FormInst | null>(null)

const form = reactive({
  key: '',
  displayName: '',
  description: '',
  topK: DEFAULT_CORPUS_TOP_K as number | null,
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
  key: [
    requiredTrimmed('请填写 key'),
    {
      trigger: ['blur', 'input'],
      validator(_rule, value: unknown) {
        if (typeof value !== 'string') {
          return new Error('key 格式无效')
        }
        const trimmed = value.trim()
        if (!CORPUS_KEY_PATTERN.test(trimmed)) {
          return new Error('key 须为小写字母开头，仅含小写字母、数字、下划线')
        }
        return true
      },
    },
  ],
  displayName: [requiredTrimmed('请填写显示名称')],
}

watch(
  () => props.show,
  (open) => {
    if (!open) {
      return
    }
    form.key = ''
    form.displayName = ''
    form.description = ''
    form.topK = DEFAULT_CORPUS_TOP_K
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
  const body: RagCorpusCreateBody = {
    key: form.key.trim(),
    displayName: form.displayName.trim(),
    topK: form.topK ?? DEFAULT_CORPUS_TOP_K,
  }
  if (form.description.trim() !== '') {
    body.description = form.description.trim()
  }
  emit('submit', body)
}
</script>

<template>
  <NModal
    :show="show"
    preset="card"
    title="新建场景库"
    style="width: 520px; max-width: 92vw"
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
      <NFormItem label="Key" path="key" required>
        <NInput v-model:value="form.key" placeholder="demo_kb" />
      </NFormItem>
      <NFormItem label="显示名称" path="displayName" required>
        <NInput v-model:value="form.displayName" placeholder="演示知识库" />
      </NFormItem>
      <NFormItem label="描述" path="description">
        <NInput v-model:value="form.description" type="textarea" placeholder="可选" :rows="2" />
      </NFormItem>
      <NFormItem label="topK" path="topK">
        <NInputNumber v-model:value="form.topK" :min="1" :max="50" style="width: 100%" />
      </NFormItem>
    </NForm>
    <template #footer>
      <div class="footer-actions">
        <NButton @click="close">取消</NButton>
        <NButton type="primary" @click="onSubmit">创建</NButton>
      </div>
    </template>
  </NModal>
</template>

<style scoped>
.footer-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
