<script setup lang="ts">
import { onMounted, onUnmounted, ref } from 'vue'

/**
 * The opening moment each time the app starts, telling the app's story in about two seconds:
 * the coin pops in, splits in two, snaps back together with a ripple (settled up), then the name
 * builds letter by letter with the tagline. A tap or a key skips it; with reduced motion it never shows.
 */
const NAME = 'SplitLedger'.split('')
const show = ref(!window.matchMedia('(prefers-reduced-motion: reduce)').matches)
const leaving = ref(false)

let timer = 0
function leave() {
  if (leaving.value) return
  leaving.value = true
  window.clearTimeout(timer)
  window.setTimeout(() => (show.value = false), 450)
}

onMounted(() => {
  if (!show.value) return
  timer = window.setTimeout(leave, 2250)
  window.addEventListener('keydown', leave, { once: true })
})
onUnmounted(() => window.removeEventListener('keydown', leave))
</script>

<template>
  <div v-if="show" class="intro" :class="{ 'intro--leaving': leaving }" role="presentation" @click="leave">
    <div class="intro__stage">
      <span class="intro__ripple" aria-hidden="true"></span>
      <svg class="intro__mark" viewBox="-256 -256 512 512" aria-hidden="true">
        <g class="intro__pulse">
          <g transform="rotate(-20)">
            <path class="intro__half intro__half--left" d="M -34 -210 A 210 210 0 0 0 -34 210 Z" />
            <path class="intro__half intro__half--right" d="M 34 -210 A 210 210 0 0 1 34 210 Z" />
          </g>
        </g>
      </svg>
    </div>
    <p class="intro__name" aria-label="SplitLedger">
      <span v-for="(letter, i) in NAME" :key="i" :style="{ animationDelay: `${1150 + i * 45}ms` }" aria-hidden="true">{{
        letter
      }}</span>
    </p>
    <p class="intro__tagline">Split costs. Settle up.</p>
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
  background: var(--hero);
  color: var(--on-hero);
  cursor: pointer;
  transition:
    opacity 0.45s ease,
    transform 0.45s ease;
}
.intro--leaving {
  opacity: 0;
  transform: scale(1.04);
  pointer-events: none;
}
.intro__stage {
  position: relative;
  width: 132px;
  height: 132px;
  margin-bottom: 22px;
}
.intro__mark {
  width: 100%;
  height: 100%;
  overflow: visible;
  animation: intro-pop 0.55s cubic-bezier(0.34, 1.56, 0.64, 1) both;
}
.intro__pulse {
  animation: intro-pulse 0.3s ease-out 1.05s both;
}
.intro__half {
  fill: var(--on-hero);
  animation: 1.1s both;
}
/* Split apart (to 0.6s), hold, then snap together one unit past the 34-unit gap so no seam shows. */
.intro__half--left {
  animation-name: intro-left;
}
.intro__half--right {
  animation-name: intro-right;
}
.intro__ripple {
  position: absolute;
  inset: 6px;
  border-radius: 50%;
  border: 3px solid var(--on-hero);
  opacity: 0;
  animation: intro-ripple 0.65s ease-out 1.05s forwards;
}
.intro__name {
  display: flex;
  font-size: 34px;
  font-weight: 700;
  letter-spacing: -0.01em;
}
.intro__name span {
  display: inline-block;
  animation: intro-rise 0.38s cubic-bezier(0.34, 1.56, 0.64, 1) both;
}
.intro__tagline {
  margin-top: 8px;
  font-size: 16px;
  font-weight: 500;
  color: var(--on-hero-muted);
  animation: intro-fade 0.4s ease-out 1.7s both;
}

@keyframes intro-pop {
  from {
    opacity: 0;
    transform: scale(0.4) rotate(-40deg);
  }
  to {
    opacity: 1;
    transform: none;
  }
}
@keyframes intro-left {
  0%,
  35% {
    transform: none;
  }
  55%,
  72% {
    transform: translateX(-30px) rotate(-6deg);
    animation-timing-function: cubic-bezier(0.6, 0, 0.3, 1.4);
  }
  100% {
    transform: translateX(35px);
  }
}
@keyframes intro-right {
  0%,
  35% {
    transform: none;
  }
  55%,
  72% {
    transform: translateX(30px) rotate(6deg);
    animation-timing-function: cubic-bezier(0.6, 0, 0.3, 1.4);
  }
  100% {
    transform: translateX(-35px);
  }
}
@keyframes intro-pulse {
  50% {
    transform: scale(1.08);
  }
}
@keyframes intro-ripple {
  from {
    opacity: 0.55;
    transform: scale(0.95);
  }
  to {
    opacity: 0;
    transform: scale(1.9);
  }
}
@keyframes intro-rise {
  from {
    opacity: 0;
    transform: translateY(22px);
  }
  to {
    opacity: 1;
    transform: none;
  }
}
@keyframes intro-fade {
  from {
    opacity: 0;
  }
  to {
    opacity: 1;
  }
}
</style>
