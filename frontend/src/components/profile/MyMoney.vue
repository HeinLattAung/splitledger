<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ApiError, api } from '../../api/client'
import type { MoneySummary, Transaction, TransactionCategory, TransactionType } from '../../api/types'
import { auth } from '../../auth'
import { formatMoney, fromCents, toCents } from '../../lib/money'
import { showToast } from '../../lib/toast'
import {
  CATEGORIES,
  categoriesFor,
  categoryInfo,
  groupByDay,
  periodRange,
  signedCents,
  type Period,
} from '../../lib/transactions'
import AppIcon from '../AppIcon.vue'
import SegmentedControl from '../SegmentedControl.vue'
import { icons } from '../icons'
import TransactionSheet from './TransactionSheet.vue'

/** The personal money manager: balance, income and expenses, a summary by category, and the history. */
const currency = auth.user!.defaultCurrency
const PAGE_SIZE = 30

const PERIODS = [
  { value: 'week', label: 'Week' },
  { value: 'month', label: 'Month' },
  { value: 'year', label: 'Year' },
  { value: 'all', label: 'All' },
] as const
const period = ref<Period>('month')
const offset = ref(0)
const range = computed(() => periodRange(period.value, offset.value))
const rangeQuery = computed(() => ({ from: range.value.from?.toISOString(), to: range.value.to?.toISOString() }))
watch(period, () => (offset.value = 0))

// ---- Summary ----
const summary = ref<MoneySummary | null>(null)
const summaryError = ref('')

async function loadSummary() {
  summaryError.value = ''
  try {
    summary.value = await api.moneySummary(rangeQuery.value)
  } catch (e) {
    summaryError.value = e instanceof ApiError ? e.message : 'Could not load your totals.'
  }
}

const money = (amount: number) => formatMoney(amount, currency)
/** The balance without a plus sign, but with a minus when you're below zero. */
const balanceText = (amount: number) => (amount < 0 ? `−${money(-amount)}` : money(amount))
const signed = (cents: number) => `${cents > 0 ? '+' : cents < 0 ? '−' : ''}${money(fromCents(Math.abs(cents)))}`

const savedLine = computed(() => {
  const s = summary.value
  if (!s || (s.income === 0 && s.expense === 0)) return ''
  if (s.net > 0 && s.income > 0)
    return `You kept ${money(s.net)}, ${Math.round((s.net / s.income) * 100)}% of what came in.`
  if (s.net < 0) return `You spent ${money(-s.net)} more than came in.`
  return 'What came in and what went out are even.'
})

function breakdown(type: TransactionType) {
  const rows = (summary.value?.categories ?? []).filter((c) => c.type === type)
  const total = rows.reduce((sum, c) => sum + toCents(c.amount), 0) || 1
  return rows.map((c) => ({
    ...c,
    info: categoryInfo(c.category),
    percent: Math.round((toCents(c.amount) / total) * 100),
  }))
}
const spending = computed(() => breakdown('EXPENSE'))
const earning = computed(() => breakdown('INCOME'))

// ---- History, with filters ----
const typeFilter = ref<'ALL' | TransactionType>('ALL')
const categoryFilter = ref<TransactionCategory | ''>('')
const search = ref('')
const searchQuery = ref('')
let searchTimer: ReturnType<typeof setTimeout> | undefined
watch(search, (value) => {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => (searchQuery.value = value.trim()), 250)
})

const TYPE_FILTERS = [
  { value: 'ALL', label: 'All' },
  { value: 'INCOME', label: 'Income' },
  { value: 'EXPENSE', label: 'Expenses' },
] as const
const categoryOptions = computed(() => (typeFilter.value === 'ALL' ? CATEGORIES : categoriesFor(typeFilter.value)))
watch(typeFilter, () => {
  if (categoryFilter.value && !categoryOptions.value.some((c) => c.id === categoryFilter.value)) {
    categoryFilter.value = ''
  }
})
const filtering = computed(() => typeFilter.value !== 'ALL' || !!categoryFilter.value || !!searchQuery.value)

const items = ref<Transaction[]>([])
const nextBefore = ref<string | null>(null)
const loadingList = ref(false)
const listError = ref('')
const loaded = ref(false)

async function loadList(more = false) {
  loadingList.value = true
  listError.value = ''
  try {
    const page = await api.transactions({
      ...rangeQuery.value,
      type: typeFilter.value === 'ALL' ? undefined : typeFilter.value,
      category: categoryFilter.value || undefined,
      q: searchQuery.value || undefined,
      limit: PAGE_SIZE,
      before: more ? (nextBefore.value ?? undefined) : undefined,
    })
    items.value = more ? [...items.value, ...page.items] : page.items
    nextBefore.value = page.nextBefore
  } catch (e) {
    listError.value = e instanceof ApiError ? e.message : 'Could not load your transactions.'
  } finally {
    loadingList.value = false
    loaded.value = true
  }
}

const days = computed(() => groupByDay(items.value))
const time = new Intl.DateTimeFormat('en-GB', { hour: '2-digit', minute: '2-digit' })

function reload() {
  return Promise.all([loadSummary(), loadList()])
}
onMounted(reload)
watch(rangeQuery, reload)
watch([typeFilter, categoryFilter, searchQuery], () => loadList())

function clearFilters() {
  typeFilter.value = 'ALL'
  categoryFilter.value = ''
  search.value = ''
  searchQuery.value = ''
}

// ---- Add, edit, delete ----
const sheet = ref<{ transaction: Transaction | null; type: TransactionType } | null>(null)

async function onSaved(t: Transaction, kind: 'created' | 'updated') {
  sheet.value = null
  await reload()
  const what = t.type === 'INCOME' ? 'income' : 'expense'
  showToast({ message: kind === 'created' ? `Added ${what}: ${money(t.amount)}.` : 'Changes saved.' })
}

async function onDeleted(t: Transaction) {
  sheet.value = null
  await reload()
  showToast({ message: `Deleted ${categoryInfo(t.category).label.toLowerCase()}, ${money(t.amount)}.` })
}
</script>

<template>
  <div class="my-money">
    <div class="my-money__side">
      <section class="section period" aria-label="Period">
        <SegmentedControl v-model="period" :options="PERIODS" label="Period" class="period__choice" />
        <div v-if="period !== 'all'" class="period__nav">
          <button type="button" class="icon-btn period__step" :aria-label="`Previous ${period}`" @click="offset--">
            <AppIcon :path="icons.back" :size="20" :stroke-width="2.4" />
          </button>
          <span class="period__label" aria-live="polite">{{ range.label }}</span>
          <button
            type="button"
            class="icon-btn period__step"
            :aria-label="`Next ${period}`"
            :disabled="offset >= 0"
            @click="offset++"
          >
            <AppIcon :path="icons.chevron" :size="20" :stroke-width="2.4" />
          </button>
        </div>
      </section>

      <section class="section" aria-label="Balance">
        <p v-if="summaryError" class="note note--warn" role="alert">{{ summaryError }}</p>
        <div v-else class="balance" :aria-busy="!summary">
          <span class="balance__label">Total balance</span>
          <span class="balance__value">{{ summary ? balanceText(summary.balance) : '–' }}</span>
          <div class="balance__split">
            <div>
              <span class="balance__small">Income</span>
              <b>{{ summary ? money(summary.income) : '–' }}</b>
            </div>
            <div>
              <span class="balance__small">Expenses</span>
              <b>{{ summary ? money(summary.expense) : '–' }}</b>
            </div>
          </div>
        </div>
        <div class="quick-add">
          <button type="button" class="btn btn--outline" @click="sheet = { transaction: null, type: 'INCOME' }">
            <AppIcon :path="icons.plus" :size="18" :stroke-width="2.4" /> Income
          </button>
          <button type="button" class="btn btn--primary" @click="sheet = { transaction: null, type: 'EXPENSE' }">
            <AppIcon :path="icons.plus" :size="18" :stroke-width="2.4" /> Expense
          </button>
        </div>
      </section>

      <section v-if="summary && summary.count" class="section summary" aria-labelledby="summary-title">
        <h2 id="summary-title" class="my-money__title">Summary</h2>
        <p class="section__hint">{{ savedLine }}</p>
        <div
          v-for="block in [
            { title: 'Where it went', rows: spending, tone: 'owe' },
            { title: 'Where it came from', rows: earning, tone: 'owed' },
          ]"
          :key="block.title"
        >
          <template v-if="block.rows.length">
            <h3 class="summary__title">{{ block.title }}</h3>
            <div v-for="c in block.rows" :key="c.category" class="summary__row">
              <span class="summary__icon" :style="{ background: c.info.tile }" aria-hidden="true">
                <AppIcon :path="c.info.icon" :size="18" :stroke-width="1.9" />
              </span>
              <span class="summary__main">
                <span class="summary__name">
                  {{ c.info.label }} <span class="summary__meta">{{ c.percent }}% · {{ c.count }}×</span>
                </span>
                <span class="summary__track" aria-hidden="true">
                  <span :class="`summary__fill--${block.tone}`" :style="{ width: `${c.percent}%` }"></span>
                </span>
              </span>
              <span class="amount">{{ money(c.amount) }}</span>
            </div>
          </template>
        </div>
      </section>
    </div>

    <section class="section history" aria-labelledby="history-title">
      <div class="history__head">
        <h2 id="history-title" class="my-money__title">Transactions</h2>
        <button v-if="filtering" type="button" class="btn btn--link" @click="clearFilters">Clear filters</button>
      </div>

      <div class="filters">
        <SegmentedControl v-model="typeFilter" :options="TYPE_FILTERS" label="Show" class="filters__type" />
        <div class="filters__row">
          <label class="visually-hidden" for="tx-category-filter">Category</label>
          <select id="tx-category-filter" v-model="categoryFilter" class="input filters__select">
            <option value="">All categories</option>
            <option v-for="c in categoryOptions" :key="c.id" :value="c.id">{{ c.label }}</option>
          </select>
          <label class="visually-hidden" for="tx-search">Search notes</label>
          <input
            id="tx-search"
            v-model="search"
            class="input"
            type="search"
            placeholder="Search notes"
            autocomplete="off"
          />
        </div>
      </div>

      <p v-if="listError" class="note note--warn" role="alert">{{ listError }}</p>
      <template v-else-if="!loaded">
        <div v-for="n in 3" :key="n" class="skeleton history__skeleton" aria-hidden="true"></div>
      </template>
      <div v-else-if="!items.length" class="state history__empty">
        <strong>{{ filtering ? 'Nothing matches these filters' : `Nothing in ${range.label} yet` }}</strong>
        <span v-if="!filtering">Add what you earn and spend to see where your money goes.</span>
      </div>

      <div v-for="day in days" :key="day.key" class="day">
        <div class="day__head">
          <span>{{ day.label }}</span>
          <span :class="day.netCents >= 0 ? 'owed' : 'owe'">{{ signed(day.netCents) }}</span>
        </div>
        <ul class="list">
          <li v-for="t in day.items" :key="t.id">
            <button type="button" class="row tx" @click="sheet = { transaction: t, type: t.type }">
              <span class="tx__icon" :style="{ background: categoryInfo(t.category).tile }" aria-hidden="true">
                <AppIcon :path="categoryInfo(t.category).icon" :size="22" :stroke-width="1.9" />
              </span>
              <span class="row__main">
                <span class="row__title">{{ t.note || categoryInfo(t.category).label }}</span>
                <span class="row__sub">
                  {{ categoryInfo(t.category).label }} · {{ time.format(new Date(t.occurredAt)) }}
                </span>
              </span>
              <span class="amount tx__amount" :class="t.type === 'INCOME' ? 'owed' : ''">{{
                signed(signedCents(t))
              }}</span>
            </button>
          </li>
        </ul>
      </div>

      <button
        v-if="nextBefore"
        type="button"
        class="btn btn--outline btn--block history__more"
        :disabled="loadingList"
        @click="loadList(true)"
      >
        {{ loadingList ? 'Loading…' : 'Show older' }}
      </button>
    </section>

    <TransactionSheet
      v-if="sheet"
      :transaction="sheet.transaction"
      :initial-type="sheet.type"
      :currency="currency"
      @close="sheet = null"
      @saved="onSaved"
      @deleted="onDeleted"
    />
  </div>
</template>

<style scoped>
.my-money__title {
  font-size: 22px;
  font-weight: 700;
}

/* Period */
.period {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.period__choice {
  background: var(--surface-sunken);
}
.period__nav {
  display: grid;
  grid-template-columns: auto 1fr auto;
  align-items: center;
}
.period__label {
  text-align: center;
  font-size: 17px;
  font-weight: 600;
}
.period__step {
  background: var(--surface-sunken);
}
.period__step:disabled {
  opacity: 0.35;
  cursor: default;
}

/* Balance card: the one bold block on the screen. */
.balance {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding: 20px;
  border-radius: 24px;
  background: var(--primary);
  color: var(--on-primary);
}
.balance__label {
  font-size: 15px;
  font-weight: 500;
  opacity: 0.85;
}
.balance__value {
  font-size: 36px;
  font-weight: 700;
  letter-spacing: -0.01em;
}
.balance__split {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 12px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid color-mix(in srgb, currentColor 25%, transparent);
}
.balance__split div {
  display: flex;
  flex-direction: column;
  gap: 2px;
}
.balance__split b {
  font-size: 19px;
}
.balance__small {
  font-size: 13px;
  opacity: 0.8;
}
.quick-add {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  margin-top: 12px;
}

/* Summary */
.summary {
  display: flex;
  flex-direction: column;
  gap: 4px;
}
.summary__title {
  font-size: 16px;
  font-weight: 600;
  margin: 12px 0 2px;
}
.summary__row {
  display: grid;
  grid-template-columns: 36px minmax(0, 1fr) auto;
  align-items: center;
  gap: 12px;
  padding: 7px 0;
}
.summary__icon {
  width: 36px;
  height: 36px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  color: var(--text);
}
.summary__main {
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.summary__name {
  font-size: 15px;
  font-weight: 500;
}
.summary__meta {
  color: var(--text-muted);
  font-weight: 400;
  font-size: 13px;
}
.summary__track {
  height: 6px;
  border-radius: 3px;
  background: var(--track);
}
.summary__track span {
  display: block;
  height: 6px;
  border-radius: 3px;
}
.summary__fill--owe {
  background: var(--bar-owe);
}
.summary__fill--owed {
  background: var(--bar-owed);
}

/* History */
.history {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.history__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.filters {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.filters__type {
  background: var(--surface-sunken);
}
.filters__row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1.2fr);
  gap: 8px;
}
.filters__row .input {
  height: 44px;
  font-size: 15px;
}
.history__skeleton {
  margin: 0;
}
.history__empty {
  padding: 28px 12px;
}
.day__head {
  display: flex;
  justify-content: space-between;
  padding: 10px 0 2px;
  font-size: 14px;
  font-weight: 600;
  color: var(--text-muted);
}
.day__head .owed,
.day__head .owe {
  font-weight: 600;
}
.tx__icon {
  width: 44px;
  height: 44px;
  border-radius: 14px;
  display: grid;
  place-items: center;
  color: var(--text);
}
.tx__amount {
  font-size: 16px;
}
.history__more {
  margin-top: 4px;
}

/* Wide screens: totals and summary beside the history. */
@media (min-width: 900px) {
  .my-money {
    display: grid;
    grid-template-columns: minmax(0, 5fr) minmax(0, 6fr);
    gap: 40px;
    align-items: start;
  }
}
</style>
