<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { api } from '../api'
import { ApiError } from '../api/types'
import { messageOf } from '../inputs'

const props = defineProps<{ user?: string }>()
const emit = defineEmits<{ done: [] }>()

const username = ref(props.user ?? '')
const password = ref('')
const error = ref('')
const busy = ref(false)
const usernameInput = ref<HTMLInputElement>()
const passwordInput = ref<HTMLInputElement>()
onMounted(() => (props.user ? passwordInput : usernameInput).value!.focus())

/** 失败太多次后，还要等待的秒数 */
const wait = ref(0)
let timer: ReturnType<typeof setInterval> | undefined
function countDown(seconds: number) {
  const until = Date.now() + seconds * 1000
  wait.value = seconds
  clearInterval(timer)
  timer = setInterval(() => {
    wait.value = Math.max(0, Math.ceil((until - Date.now()) / 1000))
    if (wait.value) return
    clearInterval(timer)
    error.value = ''
  }, 500)
}
onBeforeUnmount(() => clearInterval(timer))

async function submit() {
  if (busy.value || wait.value) return
  busy.value = true
  error.value = ''
  try {
    await api.login(username.value, password.value)
    emit('done')
  } catch (e) {
    error.value = messageOf(e)
    if (e instanceof ApiError && e.retryAfter) countDown(e.retryAfter)
    password.value = ''
    await nextTick()
    passwordInput.value?.focus()
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <form class="login-form" @submit.prevent="submit">
    <label>账号 <input ref="usernameInput" v-model="username" name="username" autocomplete="username" required /></label>
    <label>密码 <input ref="passwordInput" v-model="password" name="password" type="password" autocomplete="current-password" :autofocus="!!user" required /></label>
    <p v-if="error" class="error" role="alert">{{ error }}<template v-if="wait">，请等待 {{ wait }} 秒</template></p>
    <button type="submit" class="primary" :disabled="busy || wait > 0">{{ busy ? '登录中…' : '登录' }}</button>
  </form>
</template>
