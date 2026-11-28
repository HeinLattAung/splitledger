<script setup lang="ts">
import { ref } from 'vue'
import { ApiError, api } from '../api/client'
import type { GroupDetail } from '../api/types'
import { CURRENCIES } from '../lib/currencies'
import BottomSheet from './BottomSheet.vue'

const props = defineProps<{ defaultCurrency: string }>()
const emit = defineEmits<{ close: []; created: [group: GroupDetail] }>()

const name = ref('')
const currency = ref(props.defaultCurrency)
const busy = ref(false)
const error = ref('')

async function create() {
  busy.value = true
  error.value = ''
  try {
    emit('created', await api.createGroup({ name: name.value.trim(), currency: currency.value }))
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
.new-group { display: flex; flex-direction: column; gap: 14px; }
</style>
