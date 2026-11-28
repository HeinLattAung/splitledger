<script setup lang="ts">
import { computed, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError } from '../api/client'
import type { GroupDetail } from '../api/types'
import { auth } from '../auth'
import AppIcon from '../components/AppIcon.vue'
import NewGroupSheet from '../components/NewGroupSheet.vue'
import { icons } from '../components/icons'
import { loadOverview, type GroupEntry } from '../lib/loadOverview'
import { formatTotals } from '../lib/money'
import { groupLook, initial, totals } from '../lib/overview'

const router = useRouter()
const me = auth.user!
const entries = ref<GroupEntry[] | null>(null)
const error = ref('')
const creating = ref(false)

async function load() {
  error.value = ''
  try {
    entries.value = await loadOverview(me.id)
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Could not load your groups.'
  }
}
onMounted(load)

const sums = computed(() =>
  totals((entries.value ?? []).map((e) => ({ currency: e.group.currency, status: e.status }))),
)

function onCreated(group: GroupDetail) {
  creating.value = false
  router.push(`/groups/${group.id}`)
}
</script>

<template>
  <main class="page">
    <header class="hero">
      <div class="hero__top hero__brand">
        <span class="wordmark">SplitLedger</span>
        <RouterLink to="/profile" class="profile-dot" :aria-label="`Your profile, ${me.fullName}`">{{
          initial(me.fullName)
        }}</RouterLink>
      </div>
      <div class="hero__top">
        <h1>Your groups</h1>
        <button type="button" class="btn btn--light" @click="creating = true">New group</button>
      </div>
      <div class="totals">
        <RouterLink to="/payments" class="total-box">
          <span class="total-box__label">You're owed</span>
          <span class="total-box__value owed">{{ formatTotals(sums.owed, me.defaultCurrency) }}</span>
        </RouterLink>
        <RouterLink to="/payments" class="total-box">
          <span class="total-box__label">You owe</span>
          <span class="total-box__value owe">{{ formatTotals(sums.owe, me.defaultCurrency) }}</span>
        </RouterLink>
      </div>
    </header>

    <p v-if="error" class="note note--warn error-banner" role="alert">
      {{ error }} <button type="button" class="btn btn--link" @click="load">Try again</button>
    </p>

    <template v-if="!entries && !error">
      <div v-for="n in 3" :key="n" class="skeleton" aria-hidden="true"></div>
    </template>

    <div v-else-if="entries && entries.length === 0" class="state">
      <strong>No groups yet</strong>
      <span>Make one for your next trip, your flat or your team, then add what everyone spends.</span>
      <button type="button" class="btn btn--primary" @click="creating = true">Create your first group</button>
    </div>

    <ul v-else-if="entries" class="list groups-list">
      <li v-for="entry in entries" :key="entry.group.id">
        <RouterLink :to="`/groups/${entry.group.id}`" class="row">
          <span class="tile" :style="{ background: groupLook(entry.group).tile }" aria-hidden="true">
            <AppIcon :path="groupLook(entry.group).icon" :size="28" :stroke-width="1.8" />
          </span>
          <span class="row__main">
            <span class="row__title">{{ entry.group.name }}</span>
            <span class="row__sub" :class="{ owed: entry.status.tone === 'owed', owe: entry.status.tone === 'owe' }">
              {{ entry.status.sentence }}
            </span>
          </span>
          <AppIcon :path="icons.chevron" :size="20" :stroke-width="2.4" class="chevron" />
        </RouterLink>
      </li>
    </ul>

    <NewGroupSheet
      v-if="creating"
      :default-currency="me.defaultCurrency"
      @close="creating = false"
      @created="onCreated"
    />
  </main>
</template>

<style scoped>
.profile-dot {
  width: 44px;
  height: 44px;
  border-radius: 22px;
  border: 3px solid var(--surface);
  background: var(--accent);
  color: var(--on-accent);
  display: grid;
  place-items: center;
  font-weight: 700;
  text-decoration: none;
}
.groups-list {
  padding: 8px 20px 0;
}
.row__sub {
  font-weight: 500;
}
.chevron {
  color: var(--icon-faint);
}
</style>
