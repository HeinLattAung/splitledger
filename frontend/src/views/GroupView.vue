<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { ApiError, api, newIdempotencyKey } from '../api/client'
import type { Expense, GroupBalances, GroupDetail, SuggestedTransfer } from '../api/types'
import { auth } from '../auth'
import AppIcon from '../components/AppIcon.vue'
import ExpenseSheet from '../components/ExpenseSheet.vue'
import InviteSheet from '../components/InviteSheet.vue'
import { icons } from '../components/icons'
import { dayNumber, monthShort, todayIso } from '../lib/dates'
import { formatMoney, toCents } from '../lib/money'
import { avatarColor, groupLook, groupStatus, initial, tileColor } from '../lib/overview'
import { showToast } from '../lib/toast'

const props = defineProps<{ id: string }>()
const me = auth.user!

const group = ref<GroupDetail | null>(null)
const balances = ref<GroupBalances | null>(null)
const expenses = ref<Expense[]>([])
const error = ref('')
const sheet = ref<{ kind: 'expense'; expense: Expense | null } | { kind: 'invite' } | null>(null)
const recording = ref<string | null>(null)

async function load() {
  error.value = ''
  try {
    const [g, b, e] = await Promise.all([api.group(props.id), api.balances(props.id), api.expenses(props.id)])
    group.value = g
    balances.value = b
    expenses.value = e
  } catch (e) {
    error.value =
      e instanceof ApiError && e.status === 403
        ? "You're not a member of this group."
        : e instanceof ApiError && e.status === 404
          ? 'This group no longer exists.'
          : 'Could not load this group.'
  }
}
onMounted(load)
watch(() => props.id, load)

const look = computed(() => (group.value ? groupLook(group.value) : null))
const isOwner = computed(() => group.value?.members.find((m) => m.userId === me.id)?.role === 'OWNER')
const status = computed(() => (balances.value ? groupStatus(balances.value, me.id) : null))
const currency = computed(() => group.value?.currency ?? me.defaultCurrency)
const membersLine = computed(() => {
  const members = group.value?.members ?? []
  const names = [
    ...members.filter((m) => m.userId === me.id).map(() => 'You'),
    ...members.filter((m) => m.userId !== me.id).map((m) => m.fullName),
  ]
  const list = names.length <= 1 ? names.join('') : `${names.slice(0, -1).join(', ')} and ${names[names.length - 1]}`
  return `${list}, paying in ${currency.value}`
})

const people = computed(() => {
  const rows = balances.value?.balances ?? []
  const max = Math.max(1, ...rows.map((r) => Math.abs(toCents(r.netBalance))))
  return [...rows]
    .sort((a, b) => a.netBalance - b.netBalance)
    .map((r) => {
      const cents = toCents(r.netBalance)
      const isMe = r.userId === me.id
      const sentence =
        cents < 0
          ? isMe
            ? 'You owe'
            : `${r.fullName} owes`
          : cents > 0
            ? isMe
              ? 'You get back'
              : `${r.fullName} gets back`
            : isMe
              ? "You're even"
              : `${r.fullName} is even`
      return { ...r, cents, sentence, width: `${Math.round((Math.abs(cents) / max) * 100)}%` }
    })
})

function paymentText(t: SuggestedTransfer) {
  const from = t.fromUserId === me.id ? 'You pay' : `${t.fromName} pays`
  const to = t.toUserId === me.id ? 'you' : t.toName
  return `${from} ${to}`
}

async function record(t: SuggestedTransfer) {
  recording.value = `${t.fromUserId}-${t.toUserId}`
  try {
    const settlement = await api.recordSettlement(
      props.id,
      { payerId: t.fromUserId, payeeId: t.toUserId, amount: t.amount, settlementDate: todayIso() },
      newIdempotencyKey(),
    )
    await load()
    showToast({
      message: `Payment recorded: ${formatMoney(t.amount, currency.value)}.`,
      actionLabel: 'Undo',
      action: async () => {
        await api.deleteSettlement(props.id, settlement.id)
        await load()
        showToast({ message: 'Payment undone.' })
      },
    })
  } catch (e) {
    showToast({ message: e instanceof ApiError ? e.message : 'Could not record the payment.' })
  } finally {
    recording.value = null
  }
}

async function onSaved(expense: Expense, kind: 'created' | 'updated') {
  sheet.value = null
  await load()
  showToast({ message: kind === 'created' ? `Added ${expense.description}.` : 'Changes saved.' })
}

async function onDeleted(expense: Expense) {
  sheet.value = null
  await load()
  showToast({ message: `Deleted ${expense.description}.` })
}

function paidLine(e: Expense) {
  const who = e.paidBy.userId === me.id ? 'You' : e.paidBy.fullName
  const myShare = e.splits.find((s) => s.userId === me.id)
  return myShare
    ? `${who} paid, your share ${formatMoney(myShare.amount, e.currency)}`
    : `${who} paid, not shared with you`
}
</script>

<template>
  <main class="page">
    <p v-if="error" class="state" role="alert">
      <strong>{{ error }}</strong>
      <RouterLink to="/" class="btn btn--primary">Back to your groups</RouterLink>
    </p>

    <template v-else-if="group && balances">
      <header class="hero">
        <div class="hero__top">
          <RouterLink to="/" class="icon-btn" aria-label="Back to groups"
            ><AppIcon :path="icons.back" :size="22" :stroke-width="2.4"
          /></RouterLink>
          <div class="hero__actions">
            <RouterLink :to="`/activity?group=${group.id}`" class="btn btn--light">Activity</RouterLink>
            <button v-if="isOwner" type="button" class="btn btn--primary" @click="sheet = { kind: 'invite' }">
              Invite
            </button>
          </div>
        </div>
        <div class="group-title">
          <span class="tile group-title__tile" :style="{ background: look?.tile }" aria-hidden="true">
            <AppIcon v-if="look" :path="look.icon" :size="32" :stroke-width="1.8" />
          </span>
          <div>
            <h1>{{ group.name }}</h1>
            <p class="group-title__members">{{ membersLine }}</p>
          </div>
        </div>
        <div class="total-box total-box--row">
          <span class="total-box__label">{{
            status?.tone === 'owe' ? 'You owe' : status?.tone === 'owed' ? "You're owed" : "You're even"
          }}</span>
          <span
            class="total-box__value"
            :class="status?.tone === 'owe' ? 'owe' : status?.tone === 'owed' ? 'owed' : ''"
          >
            {{ formatMoney((status?.netCents ?? 0) / 100, currency) }}
          </span>
        </div>
      </header>

      <div class="group-body">
        <div class="group-body__side">
          <section class="section" aria-labelledby="who">
            <h2 id="who" class="section__title">Who owes what</h2>
            <ul class="list">
              <li v-for="p in people" :key="p.userId" class="row person">
                <span class="avatar" :style="{ background: avatarColor(p.userId) }" aria-hidden="true">{{
                  initial(p.fullName)
                }}</span>
                <span class="row__main">
                  <span class="person__sentence">{{ p.sentence }}</span>
                  <span class="person__bar" aria-hidden="true">
                    <span><span class="person__owe" :style="{ width: p.cents < 0 ? p.width : '0%' }"></span></span>
                    <span><span class="person__owed" :style="{ width: p.cents > 0 ? p.width : '0%' }"></span></span>
                  </span>
                </span>
                <span class="amount person__amount" :class="p.cents < 0 ? 'owe' : p.cents > 0 ? 'owed' : ''">{{
                  formatMoney(p.netBalance, currency)
                }}</span>
              </li>
            </ul>
          </section>

          <section v-if="balances.suggestedTransfers.length" class="soft-card" aria-labelledby="settle">
            <div>
              <h2 id="settle" class="section__title" style="margin: 0">
                Settle up in {{ balances.suggestedTransfers.length }}
                {{ balances.suggestedTransfers.length === 1 ? 'payment' : 'payments' }}
              </h2>
              <p class="section__hint">The fewest payments that make everyone even.</p>
            </div>
            <div v-for="t in balances.suggestedTransfers" :key="t.fromUserId + t.toUserId" class="payment">
              <span class="payment__text">
                <span>{{ paymentText(t) }}</span>
                <b class="amount">{{ formatMoney(t.amount, currency) }}</b>
              </span>
              <button
                type="button"
                class="btn btn--primary"
                :disabled="recording !== null"
                :aria-label="`Record payment: ${paymentText(t)} ${formatMoney(t.amount, currency)}`"
                @click="record(t)"
              >
                {{ recording === t.fromUserId + '-' + t.toUserId ? 'Recording…' : 'Record payment' }}
              </button>
            </div>
          </section>
          <p v-else class="soft-card section__hint">Everyone is even. Nothing to settle.</p>
        </div>

        <section class="section group-body__main" aria-labelledby="exp">
          <h2 id="exp" class="section__title">Expenses</h2>
          <p v-if="expenses.length === 0" class="section__hint">
            No expenses yet. Add the first one to see who owes whom.
          </p>
          <ul class="list">
            <li v-for="e in expenses" :key="e.id">
              <button type="button" class="row" @click="sheet = { kind: 'expense', expense: e }">
                <span class="date-tile" :style="{ background: tileColor(e.id) }" aria-hidden="true">
                  <b>{{ dayNumber(e.expenseDate) }}</b><span>{{ monthShort(e.expenseDate) }}</span>
                </span>
                <span class="row__main">
                  <span class="row__title">{{ e.description }}</span>
                  <span class="row__sub">{{ paidLine(e) }}</span>
                </span>
                <span class="amount">{{ formatMoney(e.totalAmount, e.currency) }}</span>
              </button>
            </li>
          </ul>
        </section>
      </div>

      <div class="action-bar">
        <button type="button" class="btn btn--primary btn--block" @click="sheet = { kind: 'expense', expense: null }">
          <AppIcon :path="icons.plus" :size="20" :stroke-width="2.4" /> Add an expense
        </button>
      </div>

      <ExpenseSheet
        v-if="sheet?.kind === 'expense'"
        :group="group"
        :me-id="me.id"
        :expense="sheet.expense"
        @close="sheet = null"
        @saved="onSaved"
        @deleted="onDeleted"
      />
      <InviteSheet v-if="sheet?.kind === 'invite'" :group="group" @close="sheet = null" @member-added="load" />
    </template>

    <template v-else>
      <div class="hero" style="height: 220px" aria-hidden="true"></div>
      <div v-for="n in 3" :key="n" class="skeleton" aria-hidden="true"></div>
    </template>
  </main>
</template>

<style scoped>
.hero__actions {
  display: flex;
  gap: 8px;
}
.group-title {
  display: flex;
  align-items: center;
  gap: 14px;
}
.group-title__tile {
  width: 60px;
  height: 60px;
  border-radius: 20px;
}
.group-title h1 {
  font-size: 28px;
}
.group-title__members {
  font-size: 15px;
  margin-top: 3px;
}
.total-box--row {
  flex-direction: row;
  align-items: center;
  justify-content: space-between;
}
.total-box--row .total-box__label {
  font-size: 17px;
}
.total-box--row .total-box__value {
  font-size: 28px;
}
.person {
  cursor: default;
}
.person__sentence {
  font-size: 16px;
  font-weight: 500;
}
.person__bar {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  height: 8px;
}
.person__bar > span:first-child {
  display: flex;
  justify-content: flex-end;
  border-right: 2px solid #d8d1e5;
}
.person__owe {
  height: 8px;
  border-radius: 4px 0 0 4px;
  background: #f08a4b;
}
.person__owed {
  height: 8px;
  border-radius: 0 4px 4px 0;
  background: #3cb371;
  display: block;
}
.person__owe {
  display: block;
}
.person__amount {
  font-size: 18px;
}
.payment {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
  background: #fff;
  border-radius: 16px;
  padding: 10px 10px 10px 14px;
}
.payment__text {
  display: flex;
  flex-direction: column;
  gap: 2px;
  font-size: 16px;
  font-weight: 600;
}
.payment__text b {
  font-size: 18px;
}
</style>
