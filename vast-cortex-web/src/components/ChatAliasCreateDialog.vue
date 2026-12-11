<script setup lang="ts">
import { NButton, NCheckbox, NForm, NFormItem, NInput, NModal, useMessage } from 'naive-ui'
import { reactive, watch } from 'vue'

const ALIAS_PATTERN = /^[a-z][a-z0-9-]*$/
const ALIAS_MAX_LENGTH = 32

interface ChatAliasSubmit {
  alias: string
  description: string
  requiresVision: boolean
}

defineProps<{
  show: boolean
}>()

const emit = defineEmits<{
  'update:show': [boolean]
  submit: [ChatAliasSubmit]
}>()

const message = useMessage()
const form = reactive({
  alias: '',
  description: '',
  requiresVision: false,
})

watch(
  () => form.alias,
  (alias) => {
    if (alias.length > ALIAS_MAX_LENGTH) {
      form.alias = alias.slice(0, ALIAS_MAX_LENGTH)
    }
  },
)

function resetForm(): void {
  form.alias = ''
  form.description = ''
  form.requiresVision = false
}

function close(): void {
  emit('update:show', false)
}

function onSubmit(): void {
  const alias = form.alias.trim()
  if (alias === '') {
    message.warning('请填写场景名称')
    return
  }
  if (alias.length > ALIAS_MAX_LENGTH || !ALIAS_PATTERN.test(alias)) {
    message.warning(`场景名称须匹配 ${ALIAS_PATTERN.source}，且不超过 ${ALIAS_MAX_LENGTH} 字符`)
    return
  }
  emit('submit', {
    alias,
    description: form.description.trim(),
    requiresVision: form.requiresVision,
  })
}
</script>

<template>
  <NModal
    :show="show"
    preset="card"
    title="新增场景模型"
    style="width: 520px; max-width: 92vw"
    @after-leave="resetForm"
    @update:show="(value: boolean) => emit('update:show', value)"
  >
    <NForm label-placement="left" label-width="88">
      <NFormItem label="场景名称" required>
        <NInput
          v-model:value="form.alias"
          :maxlength="ALIAS_MAX_LENGTH"
          placeholder="如 fast，供调用时填写"
          @keyup.enter="onSubmit"
        />
      </NFormItem>
      <NFormItem label="显示名称">
        <NInput
          v-model:value="form.description"
          type="textarea"
          :autosize="{ minRows: 2, maxRows: 4 }"
          placeholder="卡片标题，可选；不填则显示「场景模型」"
        />
      </NFormItem>
      <NFormItem label="能力要求">
        <NCheckbox v-model:checked="form.requiresVision">须多模态</NCheckbox>
      </NFormItem>
    </NForm>

    <template #footer>
      <div class="dialog-actions">
        <NButton @click="close">取消</NButton>
        <NButton type="primary" @click="onSubmit">新增</NButton>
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
