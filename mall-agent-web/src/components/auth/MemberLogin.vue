<script setup lang="ts">
import { ref } from 'vue'
import { authenticateAgentMember } from '../../api/agent-client'

const props = withDefaults(defineProps<{
  authenticate?: (username: string, password: string) => Promise<void>
}>(), { authenticate: authenticateAgentMember })
const emit = defineEmits<{ authenticated: [] }>()
const username = ref('')
const password = ref('')
const busy = ref(false)
const failed = ref(false)

async function submit() {
  const normalizedUsername = username.value.trim()
  if (busy.value || !normalizedUsername || !password.value) return
  busy.value = true
  failed.value = false
  try {
    await props.authenticate(normalizedUsername, password.value)
    emit('authenticated')
  } catch {
    failed.value = true
  } finally {
    password.value = ''
    busy.value = false
  }
}
</script>

<template>
  <main class="member-login">
    <header>
      <strong>MALL AGENT</strong>
      <span>企业导购工作台</span>
    </header>
    <form @submit.prevent="submit">
      <h1>会员登录</h1>
      <label>账号<input v-model="username" name="username" autocomplete="username" maxlength="64"></label>
      <label>密码<input v-model="password" name="password" type="password" autocomplete="current-password" maxlength="128"></label>
      <p v-if="failed" role="alert">登录失败，请检查账号或密码。</p>
      <button type="submit" :disabled="busy">{{ busy ? '登录中' : '登录' }}</button>
    </form>
  </main>
</template>

<style scoped>
.member-login { display: grid; min-height: 100vh; grid-template-rows: 64px 1fr; background: #f4f6f8; color: #172033; }
header { display: flex; align-items: center; gap: 14px; padding: 0 28px; color: #fff; background: #111c35; }
header strong { font-size: 14px; }
header span { color: #aab8cf; font-size: 12px; }
form { align-self: center; width: min(380px, calc(100% - 32px)); margin: 0 auto; padding: 28px; border: 1px solid #dfe4eb; border-radius: 8px; background: #fff; box-shadow: 0 14px 35px rgba(31, 42, 68, .08); }
h1 { margin: 0 0 24px; font-size: 22px; }
label { display: grid; gap: 7px; margin-top: 16px; color: #4b5668; font-size: 12px; font-weight: 700; }
input { width: 100%; height: 42px; padding: 0 11px; border: 1px solid #cfd6e0; border-radius: 6px; color: #172033; background: #fff; font: inherit; }
input:focus-visible { outline: none; border-color: #155eef; box-shadow: 0 0 0 3px rgba(21, 94, 239, .18); }
p { margin: 14px 0 0; color: #c73535; font-size: 12px; }
button { width: 100%; height: 42px; margin-top: 20px; border: 0; border-radius: 6px; color: #fff; background: #155eef; font: inherit; font-weight: 700; }
button:disabled { opacity: .65; cursor: not-allowed; }
</style>
