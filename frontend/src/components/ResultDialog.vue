<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useCopy } from '../clipboard'

/** 操作结果的大弹窗，方便查看和复制很长的内容 */
const props = defineProps<{ title: string; subtitle: string; text: string; incomplete: boolean }>()
const emit = defineEmits<{ close: [] }>()

const dialog = ref<HTMLDialogElement>()
const wrap = ref(false)
const { label, copy } = useCopy('复制全部')
const lines = props.text.split('\n').length

onMounted(() => dialog.value!.showModal())
</script>

<template>
  <!-- 点击弹窗外的遮罩也能关闭 -->
  <dialog ref="dialog" class="result-dialog" :aria-label="title" @close="emit('close')" @click.self="dialog!.close()">
    <div class="dialog-content">
      <header class="panel-head">
        <h2>{{ title }}</h2>
        <span class="muted">{{ subtitle }} · {{ lines }} 行，{{ text.length }} 个字符</span>
        <span class="spacer" />
        <label><input v-model="wrap" type="checkbox" />自动换行</label>
        <button type="button" class="primary" autofocus @click="copy(text)">{{ label }}</button>
        <button type="button" @click="dialog!.close()">关闭</button>
      </header>
      <p v-if="incomplete" class="notice warn-notice" role="alert">返回的内容太多或层级太深，下面不是完整结果，缺少的位置有“（…）”说明。</p>
      <textarea class="scroll" readonly spellcheck="false" aria-label="返回值" :wrap="wrap ? 'soft' : 'off'" :value="text" />
    </div>
  </dialog>
</template>
