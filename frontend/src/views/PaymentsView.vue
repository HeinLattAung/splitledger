<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ApiError, api, newIdempotencyKey } from '../api/client'
import type { Settlement } from '../api/types'
import { auth } from '../auth'
import { formatDayMonth, todayIso } from '../lib/dates'
import { loadOverview, type GroupEntry } from '../lib/loadOverview'
import { formatMoney, formatTotals } from '../lib/money'
import { avatarColor, initial, myTransfers, totals, type MyTransfer } from '../lib/overview'
import { showToast } from '../lib/toast'

const me = auth.user!
const entries = ref<GroupEntry[] | null>(null)
const recent = ref<Settlement[]>([])
const error = ref('')
const busy = ref<string | null>(null)

async function load() {
  error.value = ''
  try {
    entries.value = await loadOverview(me.id)
    const lists = await Promise.all(entries.value.map((e) => api.settlements(e.group.id)))
    recent.value = lists
      .flat()
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
      .slice(0, 8)
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Could not load payments.'
  }
}
onMounted(load)

const transfers = computed(() => (entries.value ?? []).flatMap((e) => myTransfers(e.group, e.balances, me.id)))
const incoming = computed(() => transfers.value.filter((t) => t.direction === 'incoming'))
const outgoing = computed(() => transfers.value.filter((t) => t.direction === 'outgoing'))
const sums = computed(() => totals((entries.value ?? []).map((e) => ({ currency: e.group.currency, status: e.status }))))
const groupName = (id: string) => entries.value?.find((e) => e.group.id === id)?.group.name ?? ''
const who = (userId: string, name: string, capital = false) => (userId === me.id ? (capital ? 'You' : 'you') : name)

async function record(t: MyTransfer) {
  busy.value = t.group.id + t.fromUserId + t.toUserId
  try {
    const settlement = await api.recordSettlement(
      t.group.id,
      { payerId: t.fromUserId, payeeId: t.toUserId, amount: t.amount, settlementDate: todayIso() },
      newIdempotencyKey(),
    )
    await load()
    showToast({
      message: `Payment recorded: ${formatMoney(t.amount, t.group.currency)}.`,
      actionLabel: 'Undo',
      action: async () => {
        await api.deleteSettlement(t.group.id, settlement.id)
        await load()
        showToast({ message: 'Payment undone.' })
      },
    })
  } catch (e) {
    showToast({ message: e instanceof ApiError ? e.message : 'Could not record the payment.' })
  } finally {
    busy.value = null
  }
}
</script>

<template>
  <main class="page">
    <header class="hero">
      <h1>Payments</h1>
      <p v-if="entries" class="hero__lead">
        <template v-if="transfers.length">Settle these and you're square with everyone.</template>
        <template v-else>You're square with everyone. Nothing to pay or collect.</template>
      </p>
      <div class="totals">
        <div class="total-box">
          <span class="total-box__label">You're owed</span>
          <span class="total-box__value owed">{{ formatTotals(sums.owed, me.defaultCurrency) }}</span>
        </div>
        <div class="total-box">
          <span class="total-box__label">You owe</span>
          <span class="total-box__value owe">{{ formatTotals(sums.owe, me.defaultCurrency) }}</span>
        </div>
      </div>
    </header>

    <p v-if="error" class="note note--warn error-banner" role="alert">{{ error }}</p>
    <template v-else-if="!entries">
      <div v-for="n in 3" :key="n" class="skeleton" aria-hidden="true"></div>
    </template>

    <template v-else>
      <section v-for="block in [
        { title: 'Owed to you', list: incoming, tone: 'owed' },
        { title: 'You owe', list: outgoing, tone: 'owe' },
      ]" :key="block.title" class="section" :aria-label="block.title">
        <template v-if="block.list.length">
          <h2 class="section__title">{{ block.title }}</h2>
          <ul class="list">
            <li v-for="t in block.list" :key="t.group.id + t.fromUserId + t.toUserId" class="row pay-row">
              <span class="avatar" :style="{ background: avatarColor(block.tone === 'owed' ? t.fromUserId : t.toUserId) }" aria-hidden="true">
                {{ initial(block.tone === 'owed' ? t.fromName : t.toName) }}
              </span>
              <span class="row__main">
                <span class="pay-row__text">{{ block.tone === 'owed' ? `${t.fromName} owes you` : `You owe ${t.toName}` }}</span>
                <span class="row__sub">{{ t.group.name }}</span>
              </span>
              <span class="row__end">
                <span class="amount pay-row__amount" :class="block.tone">{{ formatMoney(t.amount, t.group.currency) }}</span>
                <button type="button" class="btn btn--primary btn--small" :disabled="busy !== null" @click="record(t)">
                  {{ busy === t.group.id + t.fromUserId + t.toUserId ? 'Recording…' : 'Record payment' }}
                </button>
              </span>
            </li>
          </ul>
        </template>
      </section>

      <section v-if="recent.length" class="section" aria-labelledby="recent">
        <h2 id="recent" class="section__title">Recent payments</h2>
        <ul class="list">
          <li v-for="s in recent" :key="s.id" class="row recent-row">
            <span class="row__main">
              <span class="recent-row__text">{{ who(s.payer.userId, s.payer.fullName, true) }} paid {{ who(s.payee.userId, s.payee.fullName) }}</span>
              <span class="row__sub">{{ groupName(s.groupId) }}, {{ formatDayMonth(s.settlementDate) }}</span>
            </span>
            <span class="amount">{{ formatMoney(s.amount, s.currency) }}</span>
          </li>
        </ul>
      </section>
    </template>
  </main>
</template>

<style scoped>
.hero__lead { font-size: 17px; line-height: 1.4; }
.pay-row { cursor: default; }
.pay-row__text { font-size: 16px; font-weight: 500; }
.pay-row__amount { font-size: 18px; }
.recent-row { grid-template-columns: minmax(0, 1fr) auto; cursor: default; }
.recent-row__text { font-size: 15px; }
</style>
