<script setup lang="ts">
import { nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import AppIcon from './AppIcon.vue'
import { icons } from './icons'

// A modal sheet that slides up from the bottom. Closes on Escape or a tap outside,
// moves focus into itself when opened and back to where it was when closed.
defineProps<{ title: string; subtitle?: string }>()
const emit = defineEmits<{ close: [] }>()

const sheet = ref<HTMLElement | null>(null)
let previouslyFocused: HTMLElement | null = null
const titleId = `sheet-${Math.random().toString(36).slice(2)}`

function onKey(event: KeyboardEvent) {
  if (event.key === 'Escape') emit('close')
}

onMounted(async () => {
  previouslyFocused = document.activeElement as HTMLElement | null
  document.addEventListener('keydown', onKey)
  document.body.style.overflow = 'hidden'
  await nextTick()
  sheet.value?.querySelector<HTMLElement>('input, select, button:not(.icon-btn), textarea')?.focus()
})

onBeforeUnmount(() => {
  document.removeEventListener('keydown', onKey)
  document.body.style.overflow = ''
  previouslyFocused?.focus()
})
</script>

<template>
  <Teleport to="body">
    <div class="sheet-backdrop" @click.self="emit('close')">
      <section ref="sheet" class="sheet" role="dialog" aria-modal="true" :aria-labelledby="titleId">
        <div class="sheet__handle" aria-hidden="true"></div>
        <div class="sheet__head">
          <div>
            <h2 :id="titleId">{{ title }}</h2>
            <p v-if="subtitle" class="section__hint">{{ subtitle }}</p>
          </div>
          <button type="button" class="icon-btn" aria-label="Close" @click="emit('close')">
            <AppIcon :path="icons.close" :size="20" :stroke-width="2.4" />
          </button>
        </div>
        <slot />
      </section>
    </div>
  </Teleport>
</template>
