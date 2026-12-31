<script setup lang="ts">
import { nextTick, ref, watch } from 'vue'

/** 右侧抽屉，不遮罩页面，打开时仍可操作左侧内容 */
const props = defineProps<{ open: boolean; title: string }>()
const emit = defineEmits<{ close: [] }>()
const root = ref<HTMLElement>()
watch(
  () => props.open,
  async (open) => {
    await nextTick()
    if (open) root.value?.focus()
  },
)
</script>

<template>
  <aside v-show="open" ref="root" class="drawer" tabindex="-1" :aria-label="title" @keydown.esc="emit('close')">
    <header class="panel-head">
      <h2>{{ title }}</h2>
      <span class="spacer" />
      <slot name="actions" />
      <button type="button" aria-label="关闭" @click="emit('close')">✕</button>
    </header>
    <div class="drawer-body"><slot /></div>
  </aside>
</template>
