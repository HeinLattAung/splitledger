<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ApiError, api } from '../api/client'
import type { Settlement } from '../api/types'
import { auth } from '../auth'
import PersonPaymentRow from '../components/PersonPaymentRow.vue'
import { formatDayMonth } from '../lib/dates'
import { loadOverview, type GroupEntry } from '../lib/loadOverview'
import { formatMoney, formatTotals } from '../lib/money'
import { byPerson, myTransfers, totals, type MyTransfer } from '../lib/overview'
import { recordPayments } from '../lib/payments'

const RECENT_LIMIT = 8

const me = auth.user!
const entries = ref<GroupEntry[] | null>(null)
const recent = ref<Settlement[]>([])
const error = ref('')
const busyKey = ref<string | null>(null)
const openKey = ref<string | null>(null)

async function load() {
  error.value = ''
  try {
    entries.value = await loadOverview(me.id)
    const lists = await Promise.all(entries.value.map((e) => api.settlements(e.group.id)))
    recent.value = lists
      .flat()
      .sort((a, b) => b.createdAt.localeCompare(a.createdAt))
      .slice(0, RECENT_LIMIT)
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Could not load payments.'
  }
}
onMounted(load)

const transfers = computed(() => (entries.value ?? []).flatMap((e) => myTransfers(e.group, e.balances, me.id)))
const sums = computed(() =>
  totals((entries.value ?? []).map((e) => ({ currency: e.group.currency, status: e.status }))),
)

/** People grouped by direction; empty groups are left out so they leave no gap. */
const blocks = computed(() => {
  const people = byPerson(transfers.value)
  return [
    { title: 'Owed to you', people: people.filter((p) => p.netCents > 0) },
    { title: 'You owe', people: people.filter((p) => p.netCents < 0) },
    { title: 'Even overall', people: people.filter((p) => p.netCents === 0) },
  ].filter((b) => b.people.length)
})

const groupName = (id: string) => entries.value?.find((e) => e.group.id === id)?.group.name ?? ''
const who = (userId: string, name: string, capital = false) => (userId === me.id ? (capital ? 'You' : 'you') : name)

async function record(list: MyTransfer[], key: string) {
  busyKey.value = key
  try {
    await recordPayments(
      list.map((t) => ({
        groupId: t.group.id,
        currency: t.group.currency,
        payerId: t.fromUserId,
        payeeId: t.toUserId,
        amount: t.amount,
      })),
      load,
    )
  } finally {
    busyKey.value = null
  }
}
</script>

<template>
  <main class="page">
    <header class="hero">
      <h1>Payments</h1>
      <p v-if="entries" class="hero__lead">
        {{
          transfers.length
            ? "Settle these and you're square with everyone."
            : "You're square with everyone. Nothing to pay or collect."
        }}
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

    <div v-else class="payments">
      <div>
        <section v-for="block in blocks" :key="block.title" class="section" :aria-label="block.title">
          <h2 class="section__title">{{ block.title }}</h2>
          <ul class="list">
            <PersonPaymentRow
              v-for="person in block.people"
              :key="person.key"
              :person="person"
              :open="openKey === person.key"
              :busy-key="busyKey"
              @toggle="openKey = openKey === person.key ? null : person.key"
              @record="record"
            />
          </ul>
        </section>
      </div>

      <section v-if="recent.length" class="section" aria-labelledby="recent">
        <h2 id="recent" class="section__title">Recent payments</h2>
        <ul class="list">
          <li v-for="s in recent" :key="s.id" class="row recent">
            <span class="row__main">
              <span class="recent__text">
                {{ who(s.payer.userId, s.payer.fullName, true) }} paid {{ who(s.payee.userId, s.payee.fullName) }}
              </span>
              <span class="row__sub one-line">{{ groupName(s.groupId) }}, {{ formatDayMonth(s.settlementDate) }}</span>
            </span>
            <span class="amount">{{ formatMoney(s.amount, s.currency) }}</span>
          </li>
        </ul>
      </section>
    </div>
  </main>
</template>

<style scoped>
.hero__lead {
  font-size: 17px;
  line-height: 1.4;
}
.recent {
  grid-template-columns: minmax(0, 1fr) auto;
  cursor: default;
}
.recent__text {
  font-size: 15px;
}

/* Wide screens: who owes what beside the payment history. */
@media (min-width: 900px) {
  .payments {
    display: grid;
    grid-template-columns: minmax(0, 3fr) minmax(0, 2fr);
    gap: 40px;
    align-items: start;
  }
}
</style>
