<script setup lang="ts">
import { computed, ref } from 'vue'

const props = withDefaults(defineProps<{ busy: boolean, maxLength?: number }>(), { maxLength: 2000 })
const emit = defineEmits<{ send: [content: string], stop: [] }>()
const value = ref('')
const composing = ref(false)
const trimmed = computed(() => value.value.trim())
const invalid = computed(() => trimmed.value.length === 0 || value.value.length > props.maxLength)

function send() {
  if (props.busy || composing.value || invalid.value) return
  emit('send', trimmed.value)
  value.value = ''
}

function onKeydown(event: KeyboardEvent) {
  if (event.key !== 'Enter' || event.shiftKey || event.isComposing || composing.value) return
  event.preventDefault()
  send()
}
</script>

<template>
  <form class="message-composer" aria-label="消息输入区" @submit.prevent="send">
    <label class="sr-only" for="agent-message">向智能导购发送消息</label>
    <textarea
      id="agent-message"
      v-model="value"
      aria-label="向智能导购发送消息"
      :aria-invalid="value.length > maxLength"
      :maxlength="maxLength + 1"
      :disabled="busy"
      placeholder="描述预算、用途、品牌偏好或需要对比的商品…"
      rows="3"
      @compositionstart="composing = true"
      @compositionend="composing = false"
      @keydown="onKeydown"
    />
    <div class="composer-footer">
      <span :class="{ 'is-error': value.length > maxLength }">{{ value.length }} / {{ maxLength }}<template v-if="value.length > maxLength">，最多 {{ maxLength }} 个字符</template></span>
      <div class="composer-actions">
        <button v-if="busy" data-testid="stop-message" class="button button-secondary" type="button" @click="emit('stop')">停止生成</button>
        <button data-testid="send-message" class="button button-primary" type="submit" :disabled="busy || invalid">{{ busy ? '响应中…' : '发送' }}</button>
      </div>
    </div>
  </form>
</template>
