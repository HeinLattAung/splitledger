<script setup lang="ts">
import { computed } from 'vue'
import { formatMoney } from '../lib/money'
import { avatarColor, initial, type MyTransfer, type PersonBalance } from '../lib/overview'
import AppIcon from './AppIcon.vue'
import { icons } from './icons'

/** One person on the Payments screen: their total across groups, and the per-group payments behind a tap. */
const props = defineProps<{ person: PersonBalance; open: boolean; busyKey: string | null }>()
const emit = defineEmits<{ toggle: []; record: [transfers: MyTransfer[], key: string] }>()

const p = computed(() => props.person)
const detailId = computed(() => `pay-${p.value.key}`)
const tone = computed(() => (p.value.netCents > 0 ? 'owed' : p.value.netCents < 0 ? 'owe' : ''))
const sentence = computed(() => {
  if (p.value.netCents > 0) return `${p.value.name} owes you`
  if (p.value.netCents < 0) return `You owe ${p.value.name}`
  return `You and ${p.value.name} are even overall`
})
const groupsLine = computed(() =>
  p.value.transfers.length === 1 ? p.value.transfers[0].group.name : `${p.value.transfers.length} groups`,
)

const transferKey = (t: MyTransfer) => t.group.id + t.fromUserId + t.toUserId
const transferLine = (t: MyTransfer) =>
  `${t.direction === 'incoming' ? `${t.fromName} owes you` : `You owe ${t.toName}`} ${formatMoney(t.amount, t.group.currency)}`
</script>

<template>
  <li>
    <button type="button" class="row head" :aria-expanded="open" :aria-controls="detailId" @click="emit('toggle')">
      <span class="avatar" :style="{ background: avatarColor(p.userId) }" aria-hidden="true">{{
        initial(p.name)
      }}</span>
      <span class="row__main">
        <span class="head__text">{{ sentence }}</span>
        <span class="row__sub one-line">{{ groupsLine }}</span>
      </span>
      <span class="head__end">
        <span class="amount head__amount" :class="tone">{{ formatMoney(Math.abs(p.netCents) / 100, p.currency) }}</span>
        <AppIcon :path="icons.chevron" :size="18" :stroke-width="2.4" class="head__chevron" />
      </span>
    </button>

    <div v-if="open" :id="detailId" class="detail">
      <div v-for="t in p.transfers" :key="transferKey(t)" class="detail__row">
        <span class="detail__text">
          <b>{{ t.group.name }}</b>
          <span>{{ transferLine(t) }}</span>
        </span>
        <button
          type="button"
          class="btn btn--light btn--small"
          :disabled="busyKey !== null"
          @click="emit('record', [t], transferKey(t))"
        >
          {{ busyKey === transferKey(t) ? 'Recording…' : 'Record payment' }}
        </button>
      </div>
      <button
        v-if="p.transfers.length > 1"
        type="button"
        class="btn btn--primary btn--block"
        :disabled="busyKey !== null"
        @click="emit('record', p.transfers, p.key)"
      >
        {{ busyKey === p.key ? 'Recording…' : `Record all ${p.transfers.length} payments` }}
      </button>
      <p class="detail__hint">Each payment is recorded in its own group, so every group stays even.</p>
    </div>
  </li>
</template>

<style scoped>
.head__text {
  font-size: 16px;
  font-weight: 500;
}
.head__end {
  display: flex;
  align-items: center;
  gap: 6px;
}
.head__amount {
  font-size: 18px;
}
.head__chevron {
  color: var(--icon-faint);
  transition: transform 0.15s;
}
.head[aria-expanded='true'] .head__chevron {
  transform: rotate(90deg);
}
.detail {
  display: flex;
  flex-direction: column;
  gap: 8px;
  margin: 0 0 12px;
  padding: 12px;
  border-radius: 18px;
  background: var(--sun-soft);
}
.detail__row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  align-items: center;
  gap: 10px;
}
.detail__text {
  display: flex;
  flex-direction: column;
  gap: 1px;
  font-size: 14px;
}
.detail__text b {
  font-size: 15px;
}
.detail__hint {
  font-size: 13px;
  color: var(--text-muted);
}
@media (prefers-reduced-motion: reduce) {
  .head__chevron {
    transition: none;
  }
}
</style>
