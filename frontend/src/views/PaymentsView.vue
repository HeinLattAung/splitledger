<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { ApiError, api, newIdempotencyKey } from '../api/client'
import type { Settlement } from '../api/types'
import { auth } from '../auth'
import { formatDayMonth, todayIso } from '../lib/dates'
import { loadOverview, type GroupEntry } from '../lib/loadOverview'
import { formatMoney, formatTotals } from '../lib/money'
import AppIcon from '../components/AppIcon.vue'
import { icons } from '../components/icons'
import {
  avatarColor,
  byPerson,
  initial,
  myTransfers,
  totals,
  type MyTransfer,
  type PersonBalance,
} from '../lib/overview'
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
const sums = computed(() =>
  totals((entries.value ?? []).map((e) => ({ currency: e.group.currency, status: e.status }))),
)
const groupName = (id: string) => entries.value?.find((e) => e.group.id === id)?.group.name ?? ''
const who = (userId: string, name: string, capital = false) => (userId === me.id ? (capital ? 'You' : 'you') : name)

const people = computed(() => byPerson(transfers.value))
const incoming = computed(() => people.value.filter((p) => p.netCents > 0))
const outgoing = computed(() => people.value.filter((p) => p.netCents < 0))
const even = computed(() => people.value.filter((p) => p.netCents === 0))
const open = ref<string | null>(null)

function sentence(p: PersonBalance) {
  if (p.netCents > 0) return `${p.name} owes you`
  if (p.netCents < 0) return `You owe ${p.name}`
  return `You and ${p.name} are even overall`
}
const groupsLine = (p: PersonBalance) =>
  p.transfers.length === 1 ? p.transfers[0].group.name : `${p.transfers.length} groups`
const transferLine = (t: MyTransfer) => (t.direction === 'incoming' ? `${t.fromName} owes you` : `You owe ${t.toName}`)
const transferKey = (t: MyTransfer) => t.group.id + t.fromUserId + t.toUserId

/** Records each payment in its own group; one Undo removes them all. */
async function record(list: MyTransfer[], key: string) {
  busy.value = key
  const done: { groupId: string; id: string }[] = []
  try {
    for (const t of list) {
      const s = await api.recordSettlement(
        t.group.id,
        { payerId: t.fromUserId, payeeId: t.toUserId, amount: t.amount, settlementDate: todayIso() },
        newIdempotencyKey(),
      )
      done.push({ groupId: t.group.id, id: s.id })
    }
    await load()
    const first = list[0]
    showToast({
      message:
        list.length === 1
          ? `Payment recorded: ${formatMoney(first.amount, first.group.currency)}.`
          : `${list.length} payments recorded.`,
      actionLabel: 'Undo',
      action: async () => {
        for (const d of done) await api.deleteSettlement(d.groupId, d.id)
        await load()
        showToast({ message: list.length === 1 ? 'Payment undone.' : 'Payments undone.' })
      },
    })
  } catch (e) {
    if (done.length) await load()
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
      <section
        v-for="block in [
          { title: 'Owed to you', list: incoming },
          { title: 'You owe', list: outgoing },
          { title: 'Even overall', list: even },
        ]"
        :key="block.title"
        class="section"
        :aria-label="block.title"
      >
        <template v-if="block.list.length">
          <h2 class="section__title">{{ block.title }}</h2>
          <ul class="list">
            <li v-for="p in block.list" :key="p.key" class="person">
              <button
                type="button"
                class="row person__head"
                :aria-expanded="open === p.key"
                :aria-controls="`pay-${p.key}`"
                @click="open = open === p.key ? null : p.key"
              >
                <span class="avatar" :style="{ background: avatarColor(p.userId) }" aria-hidden="true">{{
                  initial(p.name)
                }}</span>
                <span class="row__main">
                  <span class="person__text">{{ sentence(p) }}</span>
                  <span class="row__sub">{{ groupsLine(p) }}</span>
                </span>
                <span class="person__end">
                  <span class="amount person__amount" :class="p.netCents > 0 ? 'owed' : p.netCents < 0 ? 'owe' : ''">
                    {{ formatMoney(Math.abs(p.netCents) / 100, p.currency) }}
                  </span>
                  <AppIcon :path="icons.chevron" :size="18" :stroke-width="2.4" class="person__chevron" />
                </span>
              </button>
              <div v-if="open === p.key" :id="`pay-${p.key}`" class="person__detail">
                <div v-for="t in p.transfers" :key="transferKey(t)" class="detail-row">
                  <span class="detail-row__text">
                    <b>{{ t.group.name }}</b>
                    <span>{{ transferLine(t) }} {{ formatMoney(t.amount, t.group.currency) }}</span>
                  </span>
                  <button
                    type="button"
                    class="btn btn--light btn--small"
                    :disabled="busy !== null"
                    @click="record([t], transferKey(t))"
                  >
                    {{ busy === transferKey(t) ? 'Recording…' : 'Record payment' }}
                  </button>
                </div>
                <button
                  v-if="p.transfers.length > 1"
                  type="button"
                  class="btn btn--primary btn--block"
                  :disabled="busy !== null"
                  @click="record(p.transfers, p.key)"
                >
                  {{ busy === p.key ? 'Recording…' : `Record all ${p.transfers.length} payments` }}
                </button>
                <p class="detail-hint">Each payment is recorded in its own group, so every group stays even.</p>
              </div>
            </li>
          </ul>
        </template>
      </section>

      <section v-if="recent.length" class="section" aria-labelledby="recent">
        <h2 id="recent" class="section__title">Recent payments</h2>
        <ul class="list">
          <li v-for="s in recent" :key="s.id" class="row recent-row">
            <span class="row__main">
              <span class="recent-row__text"
                >{{ who(s.payer.userId, s.payer.fullName, true) }} paid
                {{ who(s.payee.userId, s.payee.fullName) }}</span
              >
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
.hero__lead {
  font-size: 17px;
  line-height: 1.4;
}
.person__head {
  width: 100%;
}
.person__text {
  font-size: 16px;
  font-weight: 500;
}
.person__end {
  display: flex;
  align-items: center;
  gap: 6px;
}
.person__amount {
  font-size: 18px;
}
.person__chevron {
  color: #b3abc4;
  transition: transform 0.15s;
}
.person__head[aria-expanded='true'] .person__chevron {
  transform: rotate(90deg);
}
.person__detail {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0 0 12px;
  padding: 12px;
  border-radius: 18px;
  background: var(--marigold-soft);
}
.detail-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
}
.detail-row__text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  font-size: 14px;
}
.detail-row__text b {
  font-size: 15px;
}
.detail-hint {
  font-size: 13px;
  color: var(--muted);
}
@media (prefers-reduced-motion: reduce) {
  .person__chevron {
    transition: none;
  }
}
.recent-row {
  grid-template-columns: minmax(0, 1fr) auto;
  cursor: default;
}
.recent-row__text {
  font-size: 15px;
}
</style>
