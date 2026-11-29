<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'

/**
 * The opening moment each time the app starts: the two halves of the coin snap together into one
 * (a split that settles up), the name rises in under it, then the screen fades into the app.
 * About 1.5 seconds; a tap or a key skips it, and people who ask for reduced motion never see it.
 */
const show = ref(!window.matchMedia('(prefers-reduced-motion: reduce)').matches)
const leaving = ref(false)

let timer = 0
function leave() {
  if (leaving.value) return
  leaving.value = true
  window.clearTimeout(timer)
  window.setTimeout(() => (show.value = false), 350)
}

onMounted(() => {
  if (!show.value) return
  timer = window.setTimeout(leave, 1150)
  window.addEventListener('keydown', leave, { once: true })
})
onUnmounted(() => window.removeEventListener('keydown', leave))
</script>

<template>
  <div v-if="show" class="intro" :class="{ 'intro--leaving': leaving }" role="presentation" @click="leave">
    <svg class="intro__mark" viewBox="-256 -256 512 512" aria-hidden="true">
      <g transform="rotate(-20)">
        <path class="intro__half intro__half--left" d="M -34 -210 A 210 210 0 0 0 -34 210 Z" />
        <path class="intro__half intro__half--right" d="M 34 -210 A 210 210 0 0 1 34 210 Z" />
      </g>
    </svg>
    <p class="intro__name">SplitLedger</p>
  </div>
</template>

<style scoped>
.intro {
  position: fixed;
  inset: 0;
  z-index: 1000;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 18px;
  background: var(--hero);
  color: var(--on-hero);
  cursor: pointer;
  transition: opacity 0.35s ease;
}
.intro--leaving {
  opacity: 0;
  pointer-events: none;
}
.intro__mark {
  width: 132px;
  height: 132px;
  overflow: visible;
  animation: intro-settle 0.6s cubic-bezier(0.34, 1.56, 0.64, 1) 0.15s both;
}
.intro__half {
  fill: var(--on-hero);
  animation: 0.45s cubic-bezier(0.5, 0, 0.2, 1) 0.2s both;
}
/* Each half slides 35 units towards the middle (one past the gap, so no seam shows), closing the split. */
.intro__half--left {
  animation-name: intro-close-left;
}
.intro__half--right {
  animation-name: intro-close-right;
}
.intro__name {
  font-size: 30px;
  font-weight: 700;
  letter-spacing: -0.01em;
  animation: intro-rise 0.45s ease-out 0.55s both;
}

@keyframes intro-settle {
  from {
    transform: scale(0.82);
  }
  to {
    transform: scale(1);
  }
}
@keyframes intro-close-left {
  to {
    transform: translateX(35px);
  }
}
@keyframes intro-close-right {
  to {
    transform: translateX(-35px);
  }
}
@keyframes intro-rise {
  from {
    opacity: 0;
    transform: translateY(12px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}
</style>
