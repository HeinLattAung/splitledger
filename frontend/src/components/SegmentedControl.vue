<script setup lang="ts" generic="T extends string">
/** A row of mutually exclusive buttons, such as Day / Week / Month. */
defineProps<{ options: readonly { value: T; label: string }[]; label: string }>()
const model = defineModel<T>({ required: true })
</script>

<template>
  <div class="segmented" role="group" :aria-label="label">
    <button
      v-for="option in options"
      :key="option.value"
      type="button"
      :aria-pressed="model === option.value"
      @click="model = option.value"
    >
      {{ option.label }}
    </button>
  </div>
</template>

<style scoped>
.segmented {
  display: grid;
  grid-auto-columns: minmax(0, 1fr);
  grid-auto-flow: column;
  padding: 4px;
  border-radius: 22px;
  background: var(--segment-track, var(--surface));
  color: var(--segment-text, var(--text));
}
.segmented button {
  min-height: 40px;
  border: 0;
  border-radius: 18px;
  background: transparent;
  font-size: 15px;
  font-weight: 600;
  cursor: pointer;
}
/* Containers can restyle the selected option, e.g. the periwinkle header uses its own dark plum. */
.segmented button[aria-pressed='true'] {
  background: var(--segment-selected, var(--primary));
  color: var(--on-segment-selected, var(--on-primary));
}
</style>
