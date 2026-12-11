<script setup lang="ts">
withDefaults(
  defineProps<{
    title?: string
    /** 标题下方的一行说明 */
    description?: string
    /** 内容区内边距；默认开启，表格等场景可关 */
    padded?: boolean
  }>(),
  { padded: true },
)
</script>

<template>
  <section class="panel" :class="{ padded }">
    <header v-if="title || description || $slots.extra" class="panel-head">
      <div v-if="title || description" class="panel-head-text">
        <h2 v-if="title" class="panel-title">{{ title }}</h2>
        <p v-if="description" class="panel-desc">{{ description }}</p>
      </div>
      <div v-if="$slots.extra" class="panel-extra">
        <slot name="extra" />
      </div>
    </header>
    <div class="panel-body">
      <slot />
    </div>
  </section>
</template>

<style scoped>
.panel {
  background: #fff;
  border: 1px solid #e6e8ec;
  border-radius: var(--vc-radius-card);
  overflow: hidden;
  box-shadow: 0 1px 2px rgba(67, 72, 91, 0.03);
}
.panel.padded .panel-body {
  padding: 16px 18px 18px;
}
.panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 14px 18px;
  border-bottom: 1px solid #eef0f3;
  background: #fafbfc;
}
.panel-head-text {
  min-width: 0;
}
.panel-title {
  margin: 0;
  font-size: 13px;
  font-weight: 650;
  line-height: 22px;
  color: var(--vc-text-strong);
}
.panel-desc {
  margin: 2px 0 0;
  font-size: 12px;
  line-height: 1.5;
  color: var(--vc-muted);
}
.panel-extra {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-shrink: 0;
  min-height: 22px;
}
</style>
