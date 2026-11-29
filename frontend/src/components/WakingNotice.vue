<script setup lang="ts">
import { onUnmounted, ref } from 'vue'
import { serverWaking } from '../api/client'

/** Shown while a request waits for the sleeping server to wake, so a slow first load isn't a mystery. */
const waking = ref(false)
const unsubscribe = serverWaking.subscribe((value) => (waking.value = value))
onUnmounted(unsubscribe)
</script>

<template>
  <div class="waking" role="status" aria-live="polite">
    <p v-if="waking" class="waking__note">
      <span class="waking__dot" aria-hidden="true"></span>
      Waking up the server. This can take up to a minute.
    </p>
  </div>
</template>

<style scoped>
.waking {
  position: fixed;
  top: max(12px, env(safe-area-inset-top));
  left: 0;
  right: 0;
  z-index: 900;
  display: flex;
  justify-content: center;
  padding: 0 16px;
  pointer-events: none;
}
.waking__note {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 10px 16px;
  border-radius: 999px;
  background: var(--toast);
  color: var(--on-toast);
  font-size: 14px;
  font-weight: 500;
}
.waking__dot {
  width: 8px;
  height: 8px;
  border-radius: 50%;
  background: var(--hero);
  animation: waking-blink 1s ease-in-out infinite alternate;
}
@keyframes waking-blink {
  from {
    opacity: 0.3;
  }
}
@media (prefers-reduced-motion: reduce) {
  .waking__dot {
    animation: none;
  }
}
</style>
