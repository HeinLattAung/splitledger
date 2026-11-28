<script setup lang="ts">
import { dismissToast, toastState } from '../lib/toast'

async function runAction() {
  const action = toastState.current?.action
  dismissToast()
  await action?.()
}
</script>

<template>
  <div v-if="toastState.current" class="toast" role="status" aria-live="polite">
    <span>{{ toastState.current.message }}</span>
    <button v-if="toastState.current.actionLabel" type="button" class="btn" @click="runAction">
      {{ toastState.current.actionLabel }}
    </button>
  </div>
</template>
