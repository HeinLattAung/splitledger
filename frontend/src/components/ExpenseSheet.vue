<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ApiError, api, newIdempotencyKey } from '../api/client'
import type { Expense, ExpenseInput, GroupDetail, SplitType } from '../api/types'
import { todayIso } from '../lib/dates'
import { formatMoney, fromCents, parseAmount, toCents } from '../lib/money'
import { equalSplit, inferSplitType } from '../lib/split'
import { avatarColor, initial } from '../lib/overview'
import BottomSheet from './BottomSheet.vue'

// Adds a new expense or edits an existing one (pass `expense`).
const props = defineProps<{ group: GroupDetail; meId: string; expense?: Expense | null }>()
const emit = defineEmits<{
  close: []
  saved: [expense: Expense, kind: 'created' | 'updated']
  deleted: [expense: Expense]
}>()

const members = computed(() => props.group.members)
const currency = computed(() => props.group.currency)
const isEdit = computed(() => !!props.expense)
const myRole = computed(() => members.value.find((m) => m.userId === props.meId)?.role)
const canChange = computed(() => {
  const e = props.expense
  return !e || e.createdBy === props.meId || e.paidBy.userId === props.meId || myRole.value === 'OWNER'
})

const nameOf = (userId: string) =>
  userId === props.meId ? 'You' : (members.value.find((m) => m.userId === userId)?.fullName ?? 'Someone')

// ---- form state ----
const form = reactive({
  description: '',
  amount: '',
  payerId: props.meId,
  date: todayIso(),
  mode: 'EQUAL' as SplitType,
  included: new Set<string>(members.value.map((m) => m.userId)),
  exact: {} as Record<string, string>,
})
let base: Expense | null = props.expense ?? null

function loadFrom(expense: Expense) {
  form.description = expense.description
  form.amount = expense.totalAmount.toFixed(2)
  form.payerId = expense.paidBy.userId
  form.date = expense.expenseDate
  const shares = new Map(expense.splits.map((s) => [s.userId, toCents(s.amount)]))
  form.mode = inferSplitType(toCents(expense.totalAmount), shares, expense.paidBy.userId)
  form.included = new Set(shares.keys())
  form.exact = Object.fromEntries(
    members.value.map((m) => [m.userId, shares.has(m.userId) ? fromCents(shares.get(m.userId)!).toFixed(2) : '']),
  )
}
if (props.expense) loadFrom(props.expense)

// ---- derived values ----
const totalCents = computed(() => {
  const value = parseAmount(form.amount)
  return value === null ? null : toCents(value)
})

const orderedIncluded = computed(() => members.value.map((m) => m.userId).filter((id) => form.included.has(id)))

const equalShares = computed(() =>
  totalCents.value ? equalSplit(totalCents.value, orderedIncluded.value, form.payerId) : new Map<string, number>(),
)

const extraCentNote = computed(() => {
  const n = orderedIncluded.value.length
  if (form.mode !== 'EQUAL' || !totalCents.value || n < 2 || totalCents.value % n === 0) return ''
  const leftover = totalCents.value % n
  const payerShares = orderedIncluded.value.includes(form.payerId)
  const first = payerShares ? form.payerId : orderedIncluded.value[0]
  const who = first === props.meId ? 'you take' : `${nameOf(first)} takes`
  const what = leftover === 1 ? 'the extra cent' : 'one of the extra cents'
  const why = payerShares ? (first === props.meId ? ' because you paid' : ' because they paid') : ''
  return `${formatMoney(fromCents(totalCents.value), currency.value)} doesn't divide evenly by ${n}, so ${who} ${what}${why}.`
})

const exactParsed = computed(() => {
  const result = new Map<string, number>()
  let invalid = false
  for (const m of members.value) {
    const text = (form.exact[m.userId] ?? '').trim()
    if (!text) continue
    const value = parseAmount(text)
    if (value === null) invalid = true
    else if (value > 0) result.set(m.userId, toCents(value))
  }
  return { result, invalid }
})

const exactRemaining = computed(() => {
  if (totalCents.value === null) return null
  let sum = 0
  for (const cents of exactParsed.value.result.values()) sum += cents
  return totalCents.value - sum
})

const errors = reactive<Record<string, string>>({})
const formError = ref('')
const saving = ref(false)

const canSave = computed(() => {
  if (!canChange.value || saving.value) return false
  if (!form.description.trim() || !totalCents.value || totalCents.value <= 0 || !form.date) return false
  if (form.mode === 'EQUAL') return orderedIncluded.value.length > 0
  return !exactParsed.value.invalid && exactRemaining.value === 0 && exactParsed.value.result.size > 0
})

function toggle(userId: string) {
  if (form.included.has(userId)) form.included.delete(userId)
  else form.included.add(userId)
}

function buildInput(): ExpenseInput {
  const input: ExpenseInput = {
    description: form.description.trim(),
    totalAmount: fromCents(totalCents.value!),
    expenseDate: form.date,
    paidByUserId: form.payerId,
    splitType: form.mode,
  }
  if (form.mode === 'EQUAL') input.participantUserIds = orderedIncluded.value
  else input.splits = [...exactParsed.value.result].map(([userId, cents]) => ({ userId, amount: fromCents(cents) }))
  return input
}

// ---- conflict handling ----
const conflict = reactive({ by: '', changed: new Set<string>() })

function diff(a: Expense, b: Expense): Set<string> {
  const changed = new Set<string>()
  if (a.description !== b.description) changed.add('description')
  if (a.totalAmount !== b.totalAmount) changed.add('amount')
  if (a.paidBy.userId !== b.paidBy.userId) changed.add('payer')
  if (a.expenseDate !== b.expenseDate) changed.add('date')
  const shares = (e: Expense) =>
    JSON.stringify([...e.splits].sort((x, y) => x.userId.localeCompare(y.userId)).map((s) => [s.userId, s.amount]))
  if (shares(a) !== shares(b)) changed.add('split')
  return changed
}

async function reloadAfterConflict() {
  const [list, activity] = await Promise.all([
    api.expenses(props.group.id),
    api.activity(props.group.id, { limit: 20 }).catch(() => null),
  ])
  const latest = list.find((e) => e.id === base!.id)
  if (!latest) {
    formError.value = 'Someone deleted this expense while you were editing it.'
    return
  }
  const lastEdit = activity?.items.find(
    (i) => i.type === 'EXPENSE_UPDATED' && (i.data as { after?: { id?: string } }).after?.id === latest.id,
  )
  conflict.by = lastEdit?.actor ? nameOf(lastEdit.actor.userId) : 'Someone'
  conflict.changed = diff(base!, latest)
  base = latest
  loadFrom(latest)
}

const isChanged = (field: string) => conflict.changed.has(field)

// ---- actions ----
const idempotencyKey = newIdempotencyKey()

async function save() {
  if (!canSave.value) return
  saving.value = true
  formError.value = ''
  Object.keys(errors).forEach((k) => delete errors[k])
  try {
    if (base) {
      const updated = await api.updateExpense(props.group.id, base.id, { ...buildInput(), version: base.version })
      emit('saved', updated, 'updated')
    } else {
      const created = await api.createExpense(props.group.id, buildInput(), idempotencyKey)
      emit('saved', created, 'created')
    }
  } catch (error) {
    if (error instanceof ApiError && error.status === 409 && base) {
      await reloadAfterConflict()
    } else if (error instanceof ApiError) {
      Object.assign(errors, error.fieldErrors)
      formError.value = Object.keys(error.fieldErrors).length ? 'Check the highlighted fields.' : error.message
    } else {
      formError.value = 'Something went wrong. Try again.'
    }
  } finally {
    saving.value = false
  }
}

const confirmingDelete = ref(false)

async function remove() {
  if (!base) return
  if (!confirmingDelete.value) {
    confirmingDelete.value = true
    return
  }
  saving.value = true
  try {
    await api.deleteExpense(props.group.id, base.id)
    emit('deleted', base)
  } catch (error) {
    formError.value = error instanceof ApiError ? error.message : 'Could not delete. Try again.'
    confirmingDelete.value = false
  } finally {
    saving.value = false
  }
}

const subtitle = computed(() => {
  const e = props.expense
  if (!e) return undefined
  return `Added by ${nameOf(e.createdBy) === 'You' ? 'you' : nameOf(e.createdBy)}`
})
</script>

<template>
  <BottomSheet :title="isEdit ? 'Edit expense' : 'Add an expense'" :subtitle="subtitle" @close="emit('close')">
    <form class="expense-form" novalidate @submit.prevent="save">
      <div v-if="conflict.by" class="note note--warn" role="alert">
        <strong>{{ conflict.by }} saved a change first, so yours wasn't saved.</strong>
        You're now looking at {{ conflict.by === 'You' ? 'the latest' : conflict.by + "'s" }} version, with what changed
        highlighted. Make your change again, then save.
      </div>
      <p v-if="!canChange" class="note note--sun">
        Only the person who added or paid for this expense, or a group owner, can change it.
      </p>

      <fieldset :disabled="!canChange" class="expense-form__fields">
        <div class="expense-form__row">
          <div class="field">
            <label for="exp-what">What for? <span v-if="isChanged('description')" class="tag">Changed</span></label>
            <input
              id="exp-what"
              v-model="form.description"
              class="input"
              :class="{ 'input--changed': isChanged('description') }"
              maxlength="255"
              autocomplete="off"
              placeholder="Dinner, tickets, rent…"
            />
            <span v-if="errors.description" class="field__error">{{ errors.description }}</span>
          </div>
          <div class="field">
            <label for="exp-amount"
              >Amount ({{ currency }}) <span v-if="isChanged('amount')" class="tag">Changed</span></label
            >
            <input
              id="exp-amount"
              v-model="form.amount"
              class="input input--strong"
              :class="{ 'input--changed': isChanged('amount') }"
              inputmode="decimal"
              placeholder="0.00"
              autocomplete="off"
            />
            <span v-if="form.amount && totalCents === null" class="field__error"
              >Use a number with up to 2 decimals</span
            >
            <span v-else-if="errors.totalAmount" class="field__error">{{ errors.totalAmount }}</span>
          </div>
        </div>

        <div class="grid-2 expense-form__meta">
          <div class="field">
            <label for="exp-payer">Who paid? <span v-if="isChanged('payer')" class="tag">Changed</span></label>
            <select
              id="exp-payer"
              v-model="form.payerId"
              class="input"
              :class="{ 'input--changed': isChanged('payer') }"
            >
              <option v-for="m in members" :key="m.userId" :value="m.userId">{{ nameOf(m.userId) }}</option>
            </select>
          </div>
          <div class="field">
            <label for="exp-date">When? <span v-if="isChanged('date')" class="tag">Changed</span></label>
            <input
              id="exp-date"
              v-model="form.date"
              type="date"
              class="input"
              :class="{ 'input--changed': isChanged('date') }"
            />
          </div>
        </div>

        <div class="field">
          <span class="field__label">How to split it? <span v-if="isChanged('split')" class="tag">Changed</span></span>
          <div class="grid-2" role="group" aria-label="How to split it">
            <button type="button" class="choice" :aria-pressed="form.mode === 'EQUAL'" @click="form.mode = 'EQUAL'">
              Equally
            </button>
            <button type="button" class="choice" :aria-pressed="form.mode === 'EXACT'" @click="form.mode = 'EXACT'">
              Exact amounts
            </button>
          </div>
        </div>

        <ul class="list" :aria-label="form.mode === 'EQUAL' ? 'Who shares it' : 'How much each person pays'">
          <li v-for="m in members" :key="m.userId" class="share-row">
            <input
              v-if="form.mode === 'EQUAL'"
              :id="'inc-' + m.userId"
              type="checkbox"
              :checked="form.included.has(m.userId)"
              class="share-row__check"
              @change="toggle(m.userId)"
            />
            <span class="avatar" :style="{ background: avatarColor(m.userId) }" aria-hidden="true">{{
              initial(m.fullName)
            }}</span>
            <label :for="form.mode === 'EQUAL' ? 'inc-' + m.userId : 'amt-' + m.userId" class="share-row__name">{{
              nameOf(m.userId)
            }}</label>
            <span v-if="form.mode === 'EQUAL'" class="amount">
              {{
                form.included.has(m.userId) && totalCents
                  ? formatMoney(fromCents(equalShares.get(m.userId) ?? 0), currency)
                  : '–'
              }}
            </span>
            <input
              v-else
              :id="'amt-' + m.userId"
              v-model="form.exact[m.userId]"
              class="input share-row__input"
              :class="{ 'input--changed': isChanged('split') }"
              inputmode="decimal"
              placeholder="0.00"
              autocomplete="off"
            />
          </li>
        </ul>

        <p v-if="form.mode === 'EQUAL' && extraCentNote" class="note note--good">{{ extraCentNote }}</p>
        <p v-if="form.mode === 'EQUAL' && orderedIncluded.length === 0" class="note note--warn">
          Pick at least one person to share it.
        </p>
        <p
          v-if="form.mode === 'EXACT' && exactRemaining !== null && totalCents"
          role="status"
          class="note"
          :class="exactRemaining === 0 ? 'note--good' : 'note--warn'"
        >
          <template v-if="exactRemaining === 0"
            >All {{ formatMoney(fromCents(totalCents), currency) }} is shared out.</template
          >
          <template v-else-if="exactRemaining > 0"
            >Still to share out:
            <strong class="owe">{{ formatMoney(fromCents(exactRemaining), currency) }}</strong></template
          >
          <template v-else
            >That's <strong class="owe">{{ formatMoney(fromCents(-exactRemaining), currency) }}</strong> more than the
            total.</template
          >
        </p>
      </fieldset>

      <p v-if="formError" class="note note--warn" role="alert">{{ formError }}</p>

      <div v-if="canChange" class="expense-form__actions" :class="{ 'expense-form__actions--edit': isEdit }">
        <button
          v-if="isEdit"
          type="button"
          class="btn btn--danger btn--block expense-form__delete"
          :disabled="saving"
          @click="remove"
        >
          {{ confirmingDelete ? 'Tap again to delete' : 'Delete' }}
        </button>
        <button type="submit" class="btn btn--primary btn--block" :disabled="!canSave">
          {{ saving ? 'Saving…' : isEdit ? 'Save changes' : 'Add expense' }}
        </button>
      </div>
    </form>
  </BottomSheet>
</template>

<style scoped>
/* Very narrow phones: the payer and date fields get the full width each, so the date isn't cut off. */
@media (max-width: 360px) {
  .expense-form__meta {
    grid-template-columns: minmax(0, 1fr);
  }
}
.expense-form {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.expense-form__fields {
  border: 0;
  margin: 0;
  padding: 0;
  display: flex;
  flex-direction: column;
  gap: 14px;
  min-width: 0;
}
.expense-form__row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 132px;
  gap: 10px;
}
.expense-form__actions {
  display: grid;
  gap: 10px;
}
.expense-form__actions--edit {
  grid-template-columns: auto minmax(0, 1fr);
}
.expense-form__delete {
  width: auto;
  padding: 0 18px;
  font-size: 16px;
}
.share-row {
  display: grid;
  grid-template-columns: auto 36px minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
  min-height: 48px;
}
.share-row .avatar {
  width: 36px;
  height: 36px;
  border-radius: 18px;
}
.share-row__check {
  width: 22px;
  height: 22px;
  margin: 0;
  accent-color: var(--primary);
}
.share-row__name {
  font-size: 16px;
  font-weight: 500;
}
.share-row__input {
  width: 118px;
  height: 44px;
  text-align: right;
  font-weight: 700;
}
.list:has(.share-row__input) .share-row {
  grid-template-columns: 36px minmax(0, 1fr) auto;
}
</style>
