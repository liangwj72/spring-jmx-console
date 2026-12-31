<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { loginDone, loginRequired } from '../api'
import LoginForm from './LoginForm.vue'

/** 使用中登录过期时显示，页面上的内容保持不变 */
defineProps<{ user: string }>()
const dialog = ref<HTMLDialogElement>()
const open = () => dialog.value!.showModal()
onMounted(open)

// 连续按 Esc 时浏览器会强制关闭，需要重新打开
const onClose = () => loginRequired.value && open()
const leave = () => location.reload()
</script>

<template>
  <dialog ref="dialog" class="login-dialog" aria-label="重新登录" @cancel.prevent @close="onClose">
    <h2>登录已过期</h2>
    <p class="muted">登录后继续，页面上的内容不会丢失。</p>
    <LoginForm :user="user" @done="loginDone" />
    <button type="button" class="link" @click="leave">放弃页面上的内容，回到登录页</button>
  </dialog>
</template>
