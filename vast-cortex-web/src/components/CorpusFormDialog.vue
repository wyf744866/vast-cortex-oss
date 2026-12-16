<script setup lang="ts">
import { apiErrorMessage } from '@/api/http'
import { listChunkPresets } from '@/api/rag'
import { useSystemModels } from '@/composables/useSystemModels'
import type { RagChunkPreset, RagCorpusCreateBody } from '@/types/admin'
import {
  CHUNK_PRESET_GENERAL,
  CHUNK_PRESET_SEMANTIC,
  chunkPresetSelectOptions,
} from '@/utils/chunkPresets'
import { SYSTEM_EMBEDDING_ALIAS } from '@/utils/systemModelLabels'
import type { FormInst, FormItemRule, FormRules } from 'naive-ui'
import { NButton, NForm, NFormItem, NInput, NInputNumber, NModal, NSelect, useMessage } from 'naive-ui'
import { computed, nextTick, reactive, ref, watch } from 'vue'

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
const message = useMessage()
const systemModels = useSystemModels()
const presets = ref<RagChunkPreset[]>([])
const presetsLoading = ref(false)

const form = reactive({
  key: '',
  displayName: '',
  description: '',
  topK: DEFAULT_CORPUS_TOP_K as number | null,
  chunkPresetId: CHUNK_PRESET_GENERAL,
})

const semanticDisabled = computed(() => {
  return systemModels.settled.value && !systemModels.aliasPresent(SYSTEM_EMBEDDING_ALIAS)
})

const presetOptions = computed(() => chunkPresetSelectOptions(presets.value, semanticDisabled.value))

const selectedPreset = computed(() => {
  for (const preset of presets.value) {
    if (preset.id === form.chunkPresetId) {
      return preset
    }
  }
  return null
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

watch(semanticDisabled, (disabled) => {
  if (disabled && form.chunkPresetId === CHUNK_PRESET_SEMANTIC) {
    form.chunkPresetId = CHUNK_PRESET_GENERAL
  }
})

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
    form.chunkPresetId = CHUNK_PRESET_GENERAL
    void loadPresets()
    void nextTick(() => {
      formRef.value?.restoreValidation()
    })
  },
)

async function loadPresets(): Promise<void> {
  presetsLoading.value = true
  void systemModels.refresh()
  try {
    const rows = await listChunkPresets()
    presets.value = rows ?? []
  } catch (err) {
    message.error(apiErrorMessage(err, '分块预设加载失败'))
    presets.value = [{
      id: CHUNK_PRESET_GENERAL,
      displayName: '通用',
      description: '按长度切分，适合大多数文档。',
    }]
  } finally {
    presetsLoading.value = false
  }
  if (!presets.value.some((preset) => preset.id === form.chunkPresetId)) {
    form.chunkPresetId = CHUNK_PRESET_GENERAL
  }
}

function close(): void {
  emit('update:show', false)
}

async function onSubmit(): Promise<void> {
  try {
    await formRef.value?.validate()
  } catch {
    return
  }
  if (form.chunkPresetId === CHUNK_PRESET_SEMANTIC && semanticDisabled.value) {
    message.error('未绑定系统 Embedding，不能使用语义分块')
    return
  }
  const body: RagCorpusCreateBody = {
    key: form.key.trim(),
    displayName: form.displayName.trim(),
    topK: form.topK ?? DEFAULT_CORPUS_TOP_K,
    chunkPresetId: form.chunkPresetId,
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
      <NFormItem label="分块预设" path="chunkPresetId">
        <div class="preset-field">
          <NSelect
            v-model:value="form.chunkPresetId"
            :options="presetOptions"
            :loading="presetsLoading"
          />
          <p v-if="selectedPreset != null" class="preset-hint">{{ selectedPreset.description }}</p>
          <p v-if="semanticDisabled" class="preset-hint">语义分块需要先绑定系统 Embedding。</p>
        </div>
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
.preset-field {
  width: 100%;
}
.preset-hint {
  margin: 6px 0 0;
  font-size: 12px;
  color: #8b909a;
  line-height: 1.4;
}
</style>
