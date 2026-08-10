<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import MemberLogin from './components/auth/MemberLogin.vue'
import { AGENT_AUTH_REQUIRED_EVENT, hasAgentSessionCredential } from './api/agent-client'
import { resolveAgentRuntime } from './config/runtime'
import AgentWorkbench from './layouts/AgentWorkbench.vue'

const props = defineProps<{ runtimeValue?: string; authBypass?: boolean }>()
const runtimeValue = computed(() => props.runtimeValue ?? import.meta.env.VITE_AGENT_RUNTIME ?? '')
const authBypass = computed(() => props.authBypass === true
  || import.meta.env.VITE_AGENT_AUTH_BYPASS === 'true')
const requiresLogin = computed(() => resolveAgentRuntime(runtimeValue.value).runtime === 'prod'
  && !authBypass.value)
const authenticated = ref(hasAgentSessionCredential())
const requireAuthentication = () => { authenticated.value = false }

onMounted(() => window.addEventListener(AGENT_AUTH_REQUIRED_EVENT, requireAuthentication))
onBeforeUnmount(() => window.removeEventListener(AGENT_AUTH_REQUIRED_EVENT, requireAuthentication))
</script>

<template>
  <MemberLogin v-if="requiresLogin && !authenticated" @authenticated="authenticated = true" />
  <AgentWorkbench v-else :runtime-value="runtimeValue" />
</template>
