<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError, api } from '../api/client'
import type { Expense } from '../api/types'
import { auth } from '../auth'
import AppIcon from '../components/AppIcon.vue'
import SegmentedControl from '../components/SegmentedControl.vue'
import { icons } from '../components/icons'
import { addDays, monthLong, startOfWeek, toIso, todayIso, weekdayShort } from '../lib/dates'
import { loadOverview, type GroupEntry } from '../lib/loadOverview'
import { formatMoney, formatTotals, fromCents, parseAmount, toCents } from '../lib/money'
import { initial, tileColor, totals } from '../lib/overview'
import { setTheme, themeChoice, type ThemeChoice } from '../lib/theme'
import { monthCells, myDailyShares, myItemsOn, sumRange, weekTotals } from '../lib/spending'

const router = useRouter()
const me = auth.user!
const currency = me.defaultCurrency
const today = new Date()

const entries = ref<GroupEntry[] | null>(null)
const expenses = ref<(Expense & { groupName: string })[]>([])
const error = ref('')
const PERIODS = [
  { value: 'day', label: 'Day' },
  { value: 'week', label: 'Week' },
  { value: 'month', label: 'Month' },
] as const
const period = ref<(typeof PERIODS)[number]['value']>('week')

const THEMES: { value: ThemeChoice; label: string }[] = [
  { value: 'system', label: 'Automatic' },
  { value: 'light', label: 'Light' },
  { value: 'dark', label: 'Dark' },
]

async function load() {
  error.value = ''
  try {
    entries.value = await loadOverview(me.id)
    const lists = await Promise.all(entries.value.map((e) => api.expenses(e.group.id)))
    // Spending is shown in your usual currency; groups in other currencies are left out of the charts.
    expenses.value = lists.flatMap((list, i) =>
      list.filter((e) => e.currency === currency).map((e) => ({ ...e, groupName: entries.value![i].group.name })),
    )
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Could not load your spending.'
  }
}
onMounted(load)

const otherCurrencyGroups = computed(() => (entries.value ?? []).filter((e) => e.group.currency !== currency).length)
const byDay = computed(() => myDailyShares(expenses.value, me.id))

const todayItems = computed(() => myItemsOn(expenses.value, me.id, todayIso(today)))
const todayCents = computed(() => todayItems.value.reduce((sum, i) => sum + i.shareCents, 0))

const week = computed(() => weekTotals(byDay.value, today))
const weekCents = computed(() => week.value.reduce((sum, d) => sum + d.cents, 0))
const lastWeekCents = computed(() => {
  const monday = startOfWeek(today)
  return sumRange(byDay.value, toIso(addDays(monday, -7)), toIso(addDays(monday, -1)))
})
const weekMax = computed(() => Math.max(1, ...week.value.map((d) => d.cents)))

const monthStart = toIso(new Date(today.getFullYear(), today.getMonth(), 1))
const monthEnd = toIso(new Date(today.getFullYear(), today.getMonth() + 1, 0))
const monthCents = computed(() => sumRange(byDay.value, monthStart, monthEnd))
const cells = computed(() => monthCells(byDay.value, today))
const daysLeft = new Date(today.getFullYear(), today.getMonth() + 1, 0).getDate() - today.getDate()

const money = (cents: number) => formatMoney(fromCents(cents), currency)

const headline = computed(() => {
  if (period.value === 'day') return `Today your share is ${money(todayCents.value)}`
  if (period.value === 'week') return `This week you spent ${money(weekCents.value)}`
  return `In ${monthLong(today)} you spent ${money(monthCents.value)}`
})
const subline = computed(() => {
  if (period.value === 'day') {
    const n = todayItems.value.length
    return n ? `Across ${n} ${n === 1 ? 'expense' : 'expenses'}` : 'Nothing shared with you today'
  }
  if (period.value === 'week') {
    const diff = weekCents.value - lastWeekCents.value
    return diff === 0
      ? 'The same as last week'
      : `${money(Math.abs(diff))} ${diff > 0 ? 'more' : 'less'} than last week`
  }
  return daysLeft === 0
    ? 'Last day of the month'
    : `With ${daysLeft} ${daysLeft === 1 ? 'day' : 'days'} of the month to go`
})

function heat(cents: number) {
  if (cents === 0) return 'var(--track)'
  if (cents < 1500) return 'var(--heat-1)'
  if (cents < 3000) return 'var(--heat-2)'
  return 'var(--heat-3)'
}

// ---- monthly budget (kept on this device until the API stores it) ----
const budgetKey = `splitledger.budget.${me.id}`
const budgetCents = ref<number | null>(Number(localStorage.getItem(budgetKey)) || null)
const editingBudget = ref(false)
const budgetInput = ref('')
const budgetError = ref('')

const budgetField = ref<HTMLInputElement | null>(null)

async function startBudgetEdit() {
  budgetInput.value = budgetCents.value ? fromCents(budgetCents.value).toFixed(2) : ''
  budgetError.value = ''
  editingBudget.value = true
  await nextTick()
  budgetField.value?.focus()
}
function saveBudget() {
  const value = parseAmount(budgetInput.value)
  if (value === null || value <= 0) {
    budgetError.value = 'Enter an amount like 600 or 600.00'
    return
  }
  budgetCents.value = toCents(value)
  localStorage.setItem(budgetKey, String(budgetCents.value))
  editingBudget.value = false
}
const budgetUsed = computed(() =>
  budgetCents.value ? Math.min(100, Math.round((monthCents.value / budgetCents.value) * 100)) : 0,
)
const budgetLeft = computed(() => (budgetCents.value ? budgetCents.value - monthCents.value : 0))

const sums = computed(() =>
  totals((entries.value ?? []).map((e) => ({ currency: e.group.currency, status: e.status }))),
)

const byGroup = computed(() => {
  const result = new Map<string, number>()
  for (const e of expenses.value) {
    if (e.expenseDate < monthStart || e.expenseDate > monthEnd) continue
    const mine = e.splits.find((s) => s.userId === me.id)
    if (mine) result.set(e.groupId, (result.get(e.groupId) ?? 0) + toCents(mine.amount))
  }
  const max = Math.max(1, ...result.values())
  return [...result.entries()]
    .sort((a, b) => b[1] - a[1])
    .map(([groupId, cents]) => ({
      groupId,
      name: entries.value?.find((e) => e.group.id === groupId)?.group.name ?? '',
      cents,
      width: `${Math.round((cents / max) * 100)}%`,
    }))
})

function signOut() {
  auth.signOut()
  router.replace('/signin')
}
</script>

<template>
  <main class="page">
    <header class="hero">
      <div class="profile-head">
        <span class="profile-avatar" aria-hidden="true">{{ initial(me.fullName) }}</span>
        <div class="profile-head__text">
          <h1>{{ me.fullName }}</h1>
          <p>{{ me.email }}</p>
        </div>
        <button type="button" class="icon-btn" aria-label="Log out" @click="signOut">
          <AppIcon :path="icons.logout" :size="22" />
        </button>
      </div>
      <SegmentedControl v-model="period" :options="PERIODS" label="Show spending for" />
    </header>

    <p v-if="error" class="note note--warn error-banner" role="alert">{{ error }}</p>
    <template v-else-if="!entries">
      <div v-for="n in 3" :key="n" class="skeleton" aria-hidden="true"></div>
    </template>

    <template v-else>
      <section class="section spending" aria-labelledby="spend">
        <h2 id="spend" class="spending__headline">{{ headline }}</h2>
        <p class="section__hint">{{ subline }}</p>

        <ul v-if="period === 'day'" class="list">
          <li v-for="item in todayItems" :key="item.expense.id" class="row">
            <span
              class="tile spending__tile"
              :style="{ background: tileColor(item.expense.groupId) }"
              aria-hidden="true"
            ></span>
            <span class="row__main">
              <span class="row__title">{{ item.expense.description }}</span>
              <span class="row__sub"
                >{{ (item.expense as Expense & { groupName: string }).groupName }}, your share</span
              >
            </span>
            <span class="amount">{{ money(item.shareCents) }}</span>
          </li>
        </ul>

        <div
          v-else-if="period === 'week'"
          class="chart"
          role="img"
          :aria-label="week.map((d) => `${weekdayShort(d.date)} ${money(d.cents)}`).join(', ')"
        >
          <div v-for="d in week" :key="d.iso" class="chart__col">
            <span
              class="chart__value"
              :style="{ visibility: d.isToday || d.cents === weekMax ? 'visible' : 'hidden' }"
              >{{ money(d.cents) }}</span
            >
            <span
              class="chart__bar"
              :class="{ 'chart__bar--today': d.isToday }"
              :style="{ height: `${Math.round((d.cents / weekMax) * 120)}px` }"
            ></span>
            <span class="chart__label" :class="{ 'chart__label--today': d.isToday }">{{ weekdayShort(d.date) }}</span>
          </div>
        </div>

        <div v-else class="calendar">
          <div class="calendar__head" aria-hidden="true">
            <span v-for="d in ['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun']" :key="d">{{ d }}</span>
          </div>
          <div
            class="calendar__grid"
            role="img"
            :aria-label="`${monthLong(today)}: darker yellow days are days you spent more`"
          >
            <span
              v-for="(c, i) in cells"
              :key="i"
              class="calendar__day"
              :class="{ 'calendar__day--today': c.isToday, 'calendar__day--future': c.isFuture }"
              :style="{ background: c.day === null || c.isFuture ? 'transparent' : heat(c.cents) }"
              :title="c.day ? `${c.day}: ${money(c.cents)}` : undefined"
              >{{ c.day ?? '' }}</span
            >
          </div>
        </div>

        <p v-if="otherCurrencyGroups" class="section__hint">
          Shows expenses in {{ currency }} only. {{ otherCurrencyGroups }}
          {{ otherCurrencyGroups === 1 ? 'group uses' : 'groups use' }} another currency.
        </p>
      </section>

      <section class="section money" aria-labelledby="money">
        <h2 id="money" class="spending__headline">Money management</h2>

        <div class="budget">
          <div class="budget__head">
            <span class="budget__title">{{ monthLong(today) }} budget</span>
            <button v-if="!editingBudget" type="button" class="btn btn--light btn--small" @click="startBudgetEdit">
              {{ budgetCents ? 'Change' : 'Set a budget' }}
            </button>
          </div>
          <form v-if="editingBudget" class="budget__form" @submit.prevent="saveBudget">
            <label for="budget-input" class="visually-hidden">Monthly budget in {{ currency }}</label>
            <input
              id="budget-input"
              ref="budgetField"
              v-model="budgetInput"
              class="input"
              inputmode="decimal"
              :placeholder="`Monthly budget (${currency})`"
            />
            <button type="submit" class="btn btn--primary">Save</button>
            <span v-if="budgetError" class="field__error">{{ budgetError }}</span>
          </form>
          <template v-else-if="budgetCents">
            <div
              class="budget__bar"
              role="progressbar"
              aria-label="Budget used"
              aria-valuemin="0"
              aria-valuemax="100"
              :aria-valuenow="budgetUsed"
            >
              <span :style="{ width: `${budgetUsed}%` }"></span>
            </div>
            <div class="budget__numbers">
              <span
                ><b>{{ money(monthCents) }}</b> of {{ money(budgetCents) }} spent</span
              >
              <span :class="budgetLeft >= 0 ? 'owed' : 'owe'">{{
                budgetLeft >= 0 ? `${money(budgetLeft)} left` : `${money(-budgetLeft)} over`
              }}</span>
            </div>
          </template>
          <p v-else class="section__hint">
            Set a monthly budget to see how much of it your share of shared costs uses.
          </p>
        </div>

        <div class="totals">
          <RouterLink to="/payments" class="total-box total-box--outlined">
            <span class="total-box__label">You're owed</span>
            <span class="total-box__value owed">{{ formatTotals(sums.owed, currency) }}</span>
          </RouterLink>
          <RouterLink to="/payments" class="total-box total-box--outlined">
            <span class="total-box__label">You owe</span>
            <span class="total-box__value owe">{{ formatTotals(sums.owe, currency) }}</span>
          </RouterLink>
        </div>

        <div v-if="byGroup.length">
          <h3 class="where__title">Where {{ monthLong(today) }}'s money went</h3>
          <div v-for="g in byGroup" :key="g.groupId" class="where">
            <span class="where__tile" :style="{ background: tileColor(g.groupId) }" aria-hidden="true"></span>
            <span class="where__main">
              <span>{{ g.name }}</span>
              <span class="where__track" aria-hidden="true"><span :style="{ width: g.width }"></span></span>
            </span>
            <span class="amount">{{ money(g.cents) }}</span>
          </div>
        </div>
      </section>

      <section class="section appearance" aria-labelledby="appearance">
        <h2 id="appearance" class="spending__headline">Appearance</h2>
        <SegmentedControl
          :model-value="themeChoice"
          :options="THEMES"
          label="Colour theme"
          class="appearance__control"
          @update:model-value="setTheme"
        />
        <p class="section__hint">Automatic follows your device's light or dark setting.</p>
      </section>
    </template>
  </main>
</template>

<style scoped>
.appearance {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.appearance__control {
  max-width: 420px;
  background: var(--surface-sunken);
}
.profile-head {
  display: flex;
  align-items: center;
  gap: 14px;
}
.profile-avatar {
  width: 60px;
  height: 60px;
  border-radius: 30px;
  background: var(--accent);
  border: 3px solid var(--surface);
  color: var(--on-accent);
  display: grid;
  place-items: center;
  font-size: 24px;
  font-weight: 700;
  flex: none;
}
.profile-head__text {
  flex: 1;
  min-width: 0;
}
.profile-head__text h1 {
  font-size: 24px;
}
.profile-head__text p {
  font-size: 15px;
  margin-top: 2px;
  overflow: hidden;
  text-overflow: ellipsis;
}
.spending {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.spending__headline {
  font-size: 22px;
  font-weight: 700;
  line-height: 1.3;
}
.spending__tile {
  width: 44px;
  height: 44px;
  border-radius: 14px;
}
.chart {
  height: 200px;
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 8px;
  align-items: end;
  padding: 12px;
  border-radius: 20px;
  background: var(--field);
}
.chart__col {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
  height: 100%;
}
.chart__value {
  font-size: 11px;
  font-weight: 700;
  white-space: nowrap;
}
.chart__bar {
  width: 100%;
  max-width: 30px;
  min-height: 4px;
  border-radius: 10px 10px 4px 4px;
  background: var(--primary);
}
.chart__bar--today {
  background: var(--sun);
}
.chart__label {
  font-size: 12px;
}
.chart__label--today {
  font-weight: 700;
}
.calendar {
  padding: 12px;
  border-radius: 20px;
  background: var(--field);
  display: flex;
  flex-direction: column;
  gap: 6px;
}
.calendar__head,
.calendar__grid {
  display: grid;
  grid-template-columns: repeat(7, minmax(0, 1fr));
  gap: 6px;
}
.calendar__head {
  text-align: center;
  font-size: 12px;
  font-weight: 600;
  color: var(--text-muted);
}
.calendar__day {
  height: 38px;
  border-radius: 12px;
  display: grid;
  place-items: center;
  font-size: 14px;
  font-weight: 500;
}
.calendar__day--today {
  border: 3px solid var(--text);
  font-weight: 700;
}
.calendar__day--future {
  border: 2px dashed var(--field-line);
  color: var(--text-faint);
}
.money {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.budget {
  padding: 16px;
  border-radius: 20px;
  background: var(--sun-soft);
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.budget__head {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.budget__title {
  font-size: 17px;
  font-weight: 600;
}
.budget__form {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 8px;
}
.budget__form .field__error {
  grid-column: 1 / -1;
}
.budget__bar {
  height: 14px;
  border-radius: 7px;
  background: var(--surface);
  overflow: hidden;
}
.budget__bar span {
  display: block;
  height: 100%;
  border-radius: 7px;
  background: var(--primary);
}
.budget__numbers {
  display: flex;
  justify-content: space-between;
  font-size: 15px;
  gap: 8px;
}
.total-box--outlined {
  border: 2px solid var(--line);
}
.where__title {
  font-size: 17px;
  font-weight: 600;
  margin: 6px 0 2px;
}
.where {
  display: grid;
  grid-template-columns: 40px minmax(0, 1fr) auto;
  align-items: center;
  gap: 12px;
  padding: 9px 0;
}
.where__tile {
  width: 40px;
  height: 40px;
  border-radius: 14px;
}
.where__main {
  display: flex;
  flex-direction: column;
  gap: 6px;
  font-size: 16px;
  font-weight: 500;
}
.where__track {
  height: 6px;
  border-radius: 3px;
  background: var(--track);
}
.where__track span {
  display: block;
  height: 6px;
  border-radius: 3px;
  background: var(--primary);
}
</style>
