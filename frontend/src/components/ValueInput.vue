<script setup lang="ts">
import { computed } from 'vue'
import type { Editor, Input } from '../api/types'
import { emptyInput } from '../inputs'

const props = defineProps<{ editor: Editor; label: string }>()
const model = defineModel<Input>({ required: true })

const text = computed({ get: () => (model.value as string | null) ?? '', set: (v) => (model.value = v) })
const items = computed(() => (model.value as Input[] | null) ?? [])

function setItem(i: number, v: Input) {
  model.value = items.value.map((x, k) => (k === i ? v : x))
}
function move(i: number, to: number) {
  const next = [...items.value]
  next.splice(to, 0, ...next.splice(i, 1))
  model.value = next
}
function toggleNull(e: Event) {
  model.value = (e.target as HTMLInputElement).checked ? null : emptyInput(props.editor)
}
</script>

<template>
  <div class="value-input">
    <template v-if="editor.kind === 'list'">
      <div v-if="model !== null" class="list-editor">
        <div v-for="(item, i) in items" :key="i" class="list-row">
          <span class="index">{{ i }}</span>
          <ValueInput :editor="editor.element" :label="`${label} 第 ${i} 项`" :model-value="item" @update:model-value="setItem(i, $event)" />
          <button type="button" class="icon" title="上移" :disabled="i === 0" @click="move(i, i - 1)">↑</button>
          <button type="button" class="icon" title="下移" :disabled="i === items.length - 1" @click="move(i, i + 1)">↓</button>
          <button type="button" class="icon" title="删除" @click="model = items.filter((_, k) => k !== i)">✕</button>
        </div>
        <button type="button" class="link" @click="model = [...items, emptyInput(editor.element)]">+ 添加一项</button>
      </div>
    </template>
    <select v-else-if="editor.kind === 'boolean' || editor.kind === 'enum'" v-model="text" :aria-label="label" :disabled="model === null">
      <option v-for="o in editor.kind === 'enum' ? editor.options : ['true', 'false']" :key="o">{{ o }}</option>
    </select>
    <input v-else-if="editor.kind === 'datetime'" v-model="text" type="datetime-local" step="1" :aria-label="label" :disabled="model === null" />
    <!-- 数字也用文本框：type=number 会丢失 long 的精度 -->
    <input v-else-if="editor.kind === 'number'" v-model="text" inputmode="numeric" :aria-label="label" autocomplete="off" />
    <textarea
      v-else
      v-model="text"
      :rows="text.includes('\n') || text.length > 60 ? 4 : 1"
      :aria-label="label"
      :disabled="model === null"
      :placeholder="model === null ? 'null' : '空字符串'"
    />
    <label v-if="editor.nullable" class="null-toggle"><input type="checkbox" :checked="model === null" @change="toggleNull" />{{ editor.kind === 'list' ? '整个列表设为 null' : 'null' }}</label>
  </div>
</template>
