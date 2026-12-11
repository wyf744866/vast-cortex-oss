<script setup lang="ts">
import {
  RUNTIME_COMPACTION_KEEP_MESSAGES_DEFAULT,
  RUNTIME_COMPACTION_KEEP_MESSAGES_MAX,
  RUNTIME_COMPACTION_KEEP_MESSAGES_MIN,
  RUNTIME_COMPACTION_TRIGGER_MESSAGES_DEFAULT,
  RUNTIME_COMPACTION_TRIGGER_MESSAGES_MAX,
  RUNTIME_COMPACTION_TRIGGER_MESSAGES_MIN,
  RUNTIME_COMPACTION_TRIGGER_TOKENS_DEFAULT,
  RUNTIME_COMPACTION_TRIGGER_TOKENS_MAX,
  RUNTIME_COMPACTION_TRIGGER_TOKENS_MIN,
  RUNTIME_COMPACTION_TRIGGER_TOKENS_STATIC_MIN,
  RUNTIME_MAX_ITERS_DEFAULT,
  RUNTIME_MAX_ITERS_MAX,
  RUNTIME_MAX_ITERS_MIN,
  RUNTIME_MODEL_RETRY_COUNT_DEFAULT,
  RUNTIME_MODEL_RETRY_COUNT_MAX,
  RUNTIME_MODEL_RETRY_COUNT_MIN,
  RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_DEFAULT,
  RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MAX,
  RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MIN,
  type AgentRuntimeFormState,
} from '@/utils/agentRuntimeConfig'
import { NFormItem, NInputNumber, NSwitch } from 'naive-ui'
import { computed } from 'vue'

const props = defineProps<{
  modelValue: AgentRuntimeFormState
  disabled?: boolean
}>()

const emit = defineEmits<{
  'update:modelValue': [value: AgentRuntimeFormState]
}>()

const disabled = computed(() => props.disabled === true)

function patch(partial: Partial<AgentRuntimeFormState>): void {
  emit('update:modelValue', { ...props.modelValue, ...partial })
}

function onNumber(
  key: keyof AgentRuntimeFormState,
  value: number | null,
  fallback: number,
): void {
  patch({ [key]: value == null || !Number.isFinite(value) ? fallback : value } as Partial<AgentRuntimeFormState>)
}
</script>

<template>
  <div class="resource-panel other-config-panel">
    <div class="config-block">
      <div class="config-block-head">
        <p class="block-title">执行与重试</p>
        <p class="section-note">限制单轮最大推理步数，以及模型调用失败后的额外重试次数。</p>
      </div>
      <div class="config-grid">
        <NFormItem label="最大执行步数" :show-feedback="false">
          <NInputNumber
            :value="modelValue.maxIters"
            :min="RUNTIME_MAX_ITERS_MIN"
            :max="RUNTIME_MAX_ITERS_MAX"
            :disabled="disabled"
            :show-button="false"
            class="config-number"
            @update:value="(v) => onNumber('maxIters', v, RUNTIME_MAX_ITERS_DEFAULT)"
          />
        </NFormItem>
        <NFormItem label="模型失败重试次数" :show-feedback="false">
          <NInputNumber
            :value="modelValue.modelRetryCount"
            :min="RUNTIME_MODEL_RETRY_COUNT_MIN"
            :max="RUNTIME_MODEL_RETRY_COUNT_MAX"
            :disabled="disabled"
            :show-button="false"
            class="config-number"
            @update:value="
              (v) => onNumber('modelRetryCount', v, RUNTIME_MODEL_RETRY_COUNT_DEFAULT)
            "
          />
        </NFormItem>
      </div>
    </div>

    <div class="config-block">
      <div class="config-block-head with-switch">
        <div>
          <p class="block-title">上下文压缩</p>
          <p class="section-note">
            上下文过长时自动摘要较早消息，不改动可见聊天历史。<br />
            Token 阈值：
            <code>0</code>
            跟随模型窗口（未知兜底 160000）；≥{{ RUNTIME_COMPACTION_TRIGGER_TOKENS_STATIC_MIN }}
            覆盖为固定值。消息条数：
            <code>0</code>
            表示不按条数触发。
          </p>
        </div>
        <NSwitch
          :value="modelValue.compactionEnabled"
          :disabled="disabled"
          @update:value="(v) => patch({ compactionEnabled: v })"
        />
      </div>
      <div class="config-grid">
        <NFormItem label="触发 Token 阈值" :show-feedback="false">
          <NInputNumber
            :value="modelValue.triggerTokens"
            :min="RUNTIME_COMPACTION_TRIGGER_TOKENS_MIN"
            :max="RUNTIME_COMPACTION_TRIGGER_TOKENS_MAX"
            :disabled="disabled || !modelValue.compactionEnabled"
            :show-button="false"
            class="config-number"
            @update:value="
              (v) => onNumber('triggerTokens', v, RUNTIME_COMPACTION_TRIGGER_TOKENS_DEFAULT)
            "
          />
        </NFormItem>
        <NFormItem label="触发消息条数" :show-feedback="false">
          <NInputNumber
            :value="modelValue.triggerMessages"
            :min="RUNTIME_COMPACTION_TRIGGER_MESSAGES_MIN"
            :max="RUNTIME_COMPACTION_TRIGGER_MESSAGES_MAX"
            :disabled="disabled || !modelValue.compactionEnabled"
            :show-button="false"
            class="config-number"
            @update:value="
              (v) =>
                onNumber('triggerMessages', v, RUNTIME_COMPACTION_TRIGGER_MESSAGES_DEFAULT)
            "
          />
        </NFormItem>
        <NFormItem label="摘要后保留消息数" :show-feedback="false">
          <NInputNumber
            :value="modelValue.keepMessages"
            :min="RUNTIME_COMPACTION_KEEP_MESSAGES_MIN"
            :max="RUNTIME_COMPACTION_KEEP_MESSAGES_MAX"
            :disabled="disabled || !modelValue.compactionEnabled"
            :show-button="false"
            class="config-number"
            @update:value="
              (v) => onNumber('keepMessages', v, RUNTIME_COMPACTION_KEEP_MESSAGES_DEFAULT)
            "
          />
        </NFormItem>
      </div>
    </div>

    <div class="config-block">
      <div class="config-block-head with-switch">
        <div>
          <p class="block-title">大工具结果落盘</p>
          <p class="section-note">
            单条工具结果超过字符上限时，完整内容写入工作区
            <code>large_tool_results/</code>
            ，上下文中仅保留首尾预览。建议在「工具」中保留
            <code>read_file</code>
            ，便于模型按需读取全文。
          </p>
        </div>
        <NSwitch
          :value="modelValue.toolResultEvictionEnabled"
          :disabled="disabled"
          @update:value="(v) => patch({ toolResultEvictionEnabled: v })"
        />
      </div>
      <div class="config-grid">
        <NFormItem label="单条结果字符上限" :show-feedback="false">
          <NInputNumber
            :value="modelValue.maxResultChars"
            :min="RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MIN"
            :max="RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_MAX"
            :disabled="disabled || !modelValue.toolResultEvictionEnabled"
            :show-button="false"
            class="config-number"
            @update:value="
              (v) =>
                onNumber('maxResultChars', v, RUNTIME_TOOL_RESULT_EVICTION_MAX_CHARS_DEFAULT)
            "
          />
        </NFormItem>
      </div>
    </div>
  </div>
</template>

<style scoped>
.other-config-panel {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.config-block {
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  background: #fff;
  padding: 12px 14px;
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.config-block-head {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.config-block-head.with-switch {
  flex-direction: row;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}
.block-title {
  margin: 0;
  font-size: 13px;
  font-weight: 650;
  color: var(--vc-text-strong);
}
.section-note {
  margin: 0;
  font-size: 12px;
  line-height: 1.6;
  color: #6b7280;
}
.section-note code {
  font-size: 11px;
  padding: 1px 4px;
  border-radius: var(--vc-radius-dense);
  background: #f3f4f6;
  color: #374151;
}
.config-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 4px 16px;
}
.config-number {
  width: 100%;
}
</style>
