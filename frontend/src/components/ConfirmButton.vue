<script setup lang="ts">
import { ref } from 'vue'

/** 点击后在原位确认，再执行 */
defineProps<{ label: string; question: string; disabled?: boolean; title?: string }>()
const emit = defineEmits<{ confirm: [] }>()
const confirming = ref(false)
function confirm() {
  confirming.value = false
  emit('confirm')
}
</script>

<template>
  <span class="actions">
    <template v-if="confirming && !disabled">
      <span>{{ question }}</span>
      <button type="button" class="primary" @click="confirm">确定</button>
      <button type="button" @click="confirming = false">取消</button>
    </template>
    <button v-else type="button" :disabled="disabled" :title="title" @click="confirming = true">{{ label }}</button>
  </span>
</template>
