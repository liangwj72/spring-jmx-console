<script setup lang="ts">
import { computed } from 'vue'
import type { Value } from '../api/types'
import { isIncomplete, toJson } from '../json'
import TextView from './TextView.vue'
import ValueText from './ValueText.vue'

/** 显示一个值的完整内容：list、map、bean 统一用 JSON，其他用文本 */
const props = defineProps<{ value: Value }>()
const composite = computed(() => ['list', 'map', 'bean'].includes(props.value.kind))
const long = computed(() => props.value.text.length > 60 || props.value.text.includes('\n'))
</script>

<template>
  <template v-if="composite">
    <p v-if="isIncomplete(value)" class="error">内容太多或层级太深，下面不是完整内容，缺少的位置有“（…）”说明。</p>
    <TextView :text="toJson(value)" label="JSON 内容" :wrap="false" />
  </template>
  <TextView v-else-if="long" :text="value.text" label="文本内容" wrap />
  <p v-else><ValueText :value="value" /></p>
</template>
