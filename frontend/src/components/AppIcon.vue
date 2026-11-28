<script setup lang="ts">
// A stroke icon drawn from an SVG path. Decorative unless a label is given.
withDefaults(defineProps<{ path: string; size?: number; strokeWidth?: number; label?: string }>(), {
  size: 24,
  strokeWidth: 2,
  label: undefined,
})
</script>

<template>
  <svg
    :width="size"
    :height="size"
    viewBox="0 0 24 24"
    fill="none"
    stroke="currentColor"
    :stroke-width="strokeWidth"
    stroke-linecap="round"
    stroke-linejoin="round"
    :role="label ? 'img' : undefined"
    :aria-label="label"
    :aria-hidden="label ? undefined : 'true'"
  >
    <path :d="path" />
  </svg>
</template>
