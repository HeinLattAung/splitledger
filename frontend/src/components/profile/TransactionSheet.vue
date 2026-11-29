<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ApiError, api, newIdempotencyKey } from '../../api/client'
import type { Transaction, TransactionCategory, TransactionType } from '../../api/types'
import { formatMoney, parseAmount } from '../../lib/money'
import { categoriesFor, fromLocalInput, toLocalInput } from '../../lib/transactions'
import AppIcon from '../AppIcon.vue'
import BottomSheet from '../BottomSheet.vue'
import SegmentedControl from '../SegmentedControl.vue'

/** Add a new income or expense, or change or delete an existing one. */
const props = defineProps<{ transaction: Transaction | null; initialType: TransactionType; currency: string }>()
const emit = defineEmits<{
  close: []
  saved: [transaction: Transaction, kind: 'created' | 'updated']
  deleted: [transaction: Transaction]
}>()

const TYPES = [
  { value: 'EXPENSE', label: 'Expense' },
  { value: 'INCOME', label: 'Income' },
] as const

const editing = props.transaction
const type = ref<TransactionType>(editing?.type ?? props.initialType)
const amount = ref(editing ? editing.amount.toFixed(2) : '')
const category = ref<TransactionCategory | null>(editing?.category ?? null)
const note = ref(editing?.note ?? '')
const when = ref(toLocalInput(editing ? new Date(editing.occurredAt) : new Date()))

const errors = ref<Record<string, string>>({})
const formError = ref('')
const saving = ref(false)
const confirmingDelete = ref(false)
// A retried save (double tap, flaky network) reuses the key, so it can't create the entry twice.
const idempotencyKey = newIdempotencyKey()

const categories = computed(() => categoriesFor(type.value))
// Switching between income and expense clears a category that only fits the other one.
watch(type, () => {
  if (category.value && !categories.value.some((c) => c.id === category.value)) category.value = null
})

const parsedAmount = computed(() => parseAmount(amount.value))
const canSave = computed(
  () => !saving.value && parsedAmount.value !== null && parsedAmount.value > 0 && !!category.value && !!when.value,
)
const saveLabel = computed(() => {
  if (saving.value) return 'Saving…'
  if (editing) return 'Save changes'
  const money = parsedAmount.value ? ` ${formatMoney(parsedAmount.value, props.currency)}` : ''
  return type.value === 'INCOME' ? `Add income${money}` : `Add expense${money}`
})

async function save() {
  if (!canSave.value) return
  saving.value = true
  errors.value = {}
  formError.value = ''
  const body = {
    type: type.value,
    amount: parsedAmount.value!,
    category: category.value!,
    note: note.value.trim() || null,
    occurredAt: fromLocalInput(when.value),
  }
  try {
    const result = editing
      ? await api.updateTransaction(editing.id, body)
      : await api.createTransaction(body, idempotencyKey)
    emit('saved', result, editing ? 'updated' : 'created')
  } catch (e) {
    if (e instanceof ApiError) {
      errors.value = e.fieldErrors
      formError.value = Object.keys(e.fieldErrors).length ? '' : e.message
    } else {
      formError.value = 'Could not save. Check your connection and try again.'
    }
  } finally {
    saving.value = false
  }
}

async function remove() {
  if (!editing) return
  if (!confirmingDelete.value) {
    confirmingDelete.value = true
    return
  }
  saving.value = true
  try {
    await api.deleteTransaction(editing.id)
    emit('deleted', editing)
  } catch (e) {
    formError.value = e instanceof ApiError ? e.message : 'Could not delete. Try again.'
    saving.value = false
  }
}
</script>

<template>
  <BottomSheet :title="editing ? 'Edit entry' : 'New entry'" @close="emit('close')">
    <form class="entry" novalidate @submit.prevent="save">
      <SegmentedControl v-model="type" :options="TYPES" label="Type" class="entry__type" />

      <div class="field">
        <label for="tx-amount">Amount ({{ currency }})</label>
        <input
          id="tx-amount"
          v-model="amount"
          class="input input--strong"
          inputmode="decimal"
          placeholder="0.00"
          autocomplete="off"
        />
        <span v-if="errors.amount" class="field__error">Amount {{ errors.amount }}</span>
      </div>

      <fieldset class="field entry__categories">
        <legend class="field__label">Category</legend>
        <div class="entry__grid">
          <button
            v-for="c in categories"
            :key="c.id"
            type="button"
            class="entry__category"
            :aria-pressed="category === c.id"
            @click="category = c.id"
          >
            <span class="entry__icon" :style="{ background: c.tile }" aria-hidden="true">
              <AppIcon :path="c.icon" :size="20" :stroke-width="1.9" />
            </span>
            <span>{{ c.label }}</span>
          </button>
        </div>
      </fieldset>

      <div class="field">
        <label for="tx-note">Note <span class="entry__optional">(optional)</span></label>
        <input
          id="tx-note"
          v-model="note"
          class="input"
          maxlength="255"
          :placeholder="type === 'INCOME' ? 'November salary' : 'Groceries at the market'"
          autocomplete="off"
        />
      </div>

      <div class="field">
        <label for="tx-when">Date and time</label>
        <input id="tx-when" v-model="when" class="input" type="datetime-local" />
        <span v-if="errors.occurredAt" class="field__error">Date {{ errors.occurredAt }}</span>
      </div>

      <p v-if="formError" class="note note--warn" role="alert">{{ formError }}</p>

      <div class="entry__actions" :class="{ 'entry__actions--edit': editing }">
        <button v-if="editing" type="button" class="btn btn--danger btn--block" :disabled="saving" @click="remove">
          {{ confirmingDelete ? 'Tap again to delete' : 'Delete' }}
        </button>
        <button type="submit" class="btn btn--primary btn--block" :disabled="!canSave">{{ saveLabel }}</button>
      </div>
    </form>
  </BottomSheet>
</template>

<style scoped>
.entry {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.entry__type {
  background: var(--surface-sunken);
}
.entry__categories {
  border: 0;
  padding: 0;
  margin: 0;
  min-width: 0;
}
.entry__categories legend {
  padding: 0;
  margin-bottom: 5px;
}
.entry__grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(84px, 1fr));
  gap: 8px;
}
.entry__category {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 5px;
  padding: 10px 4px 8px;
  border: 2px solid var(--field-line);
  border-radius: var(--radius-control);
  background: var(--surface);
  color: var(--text);
  font: inherit;
  font-size: 13px;
  font-weight: 500;
  cursor: pointer;
}
.entry__category[aria-pressed='true'] {
  border-color: var(--text);
  background: var(--sun-soft);
  font-weight: 600;
}
.entry__icon {
  width: 36px;
  height: 36px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  color: var(--text);
}
.entry__optional {
  color: var(--text-muted);
  font-weight: 400;
}
.entry__actions {
  display: grid;
  gap: 10px;
}
.entry__actions--edit {
  grid-template-columns: minmax(0, 1fr) minmax(0, 2fr);
}
</style>
