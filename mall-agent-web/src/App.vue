<script setup lang="ts">
import { computed, ref } from 'vue'
import MemberLogin from './components/auth/MemberLogin.vue'
import { resolveAgentRuntime } from './config/runtime'
import AgentWorkbench from './layouts/AgentWorkbench.vue'

const props = defineProps<{ runtimeValue?: string }>()
const runtimeValue = computed(() => props.runtimeValue ?? import.meta.env.VITE_AGENT_RUNTIME ?? '')
const requiresLogin = computed(() => resolveAgentRuntime(runtimeValue.value).runtime === 'prod')
const authenticated = ref(false)
</script>

<template>
  <MemberLogin v-if="requiresLogin && !authenticated" @authenticated="authenticated = true" />
  <AgentWorkbench v-else :runtime-value="runtimeValue" />
</template>
