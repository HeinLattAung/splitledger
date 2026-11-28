<script setup lang="ts">
import { computed, ref } from 'vue'
import { ApiError, api } from '../api/client'
import type { GroupDetail, GroupIcon } from '../api/types'
import { CURRENCIES } from '../lib/currencies'
import { GROUP_ICONS, guessIcon } from '../lib/groupIcons'
import AppIcon from './AppIcon.vue'
import BottomSheet from './BottomSheet.vue'

const props = defineProps<{ defaultCurrency: string }>()
const emit = defineEmits<{ close: []; created: [group: GroupDetail] }>()

const name = ref('')
const currency = ref(props.defaultCurrency)
// Follows the name ("Lisbon trip" picks Trip) until the person chooses an icon themselves.
const chosenIcon = ref<GroupIcon | null>(null)
const icon = computed<GroupIcon>(() => chosenIcon.value ?? guessIcon(name.value) ?? 'friends')
const busy = ref(false)
const error = ref('')

async function create() {
  busy.value = true
  error.value = ''
  try {
    emit('created', await api.createGroup({ name: name.value.trim(), currency: currency.value, icon: icon.value }))
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Could not create the group. Try again.'
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <BottomSheet title="New group" subtitle="For a trip, a shared flat, a team…" @close="emit('close')">
    <form class="new-group" @submit.prevent="create">
      <div class="field">
        <label for="ng-name">Group name</label>
        <input id="ng-name" v-model="name" class="input" maxlength="100" placeholder="Lisbon trip" autocomplete="off" />
      </div>
      <fieldset class="field icons">
        <legend class="field__label">Icon</legend>
        <div class="icons__grid">
          <button
            v-for="i in GROUP_ICONS"
            :key="i.id"
            type="button"
            class="icons__choice"
            :aria-pressed="icon === i.id"
            @click="chosenIcon = i.id"
          >
            <AppIcon :path="i.path" :size="24" :stroke-width="1.8" />
            <span>{{ i.label }}</span>
          </button>
        </div>
      </fieldset>
      <div class="field">
        <label for="ng-currency">Currency</label>
        <select id="ng-currency" v-model="currency" class="input">
          <option v-for="c in CURRENCIES" :key="c.code" :value="c.code">{{ c.code }} – {{ c.name }}</option>
        </select>
      </div>
      <p v-if="error" class="note note--warn" role="alert">{{ error }}</p>
      <button type="submit" class="btn btn--primary btn--block" :disabled="!name.trim() || busy">
        {{ busy ? 'Creating…' : 'Create group' }}
      </button>
    </form>
  </BottomSheet>
</template>

<style scoped>
.new-group {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.icons {
  border: 0;
  padding: 0;
  margin: 0;
  min-width: 0;
}
.icons legend {
  padding: 0;
  margin-bottom: 5px;
}
.icons__grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 8px;
}
.icons__choice {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 4px;
  padding: 10px 4px;
  border: 2px solid var(--field-line);
  border-radius: var(--radius-control);
  background: var(--surface);
  font: inherit;
  font-size: 13px;
  font-weight: 500;
  color: var(--text);
  cursor: pointer;
}
.icons__choice[aria-pressed='true'] {
  border-color: var(--text);
  background: var(--sun-soft);
  font-weight: 600;
}
.icons__choice:focus-visible {
  outline: 3px solid var(--accent);
  outline-offset: 2px;
}
</style>
