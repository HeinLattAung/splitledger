<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, api } from '../api/client'
import type { ActivityItem, GroupSummary } from '../api/types'
import { auth } from '../auth'
import { describeActivity } from '../lib/activity'
import { relativeDayLabel, timeLabel } from '../lib/dates'
import { avatarColor, initial } from '../lib/overview'

const route = useRoute()
const router = useRouter()
const me = auth.user!

const groups = ref<GroupSummary[]>([])
const items = ref<(ActivityItem & { groupName: string })[] | null>(null)
const nextBefore = ref<string | null>(null)
const error = ref('')
const loadingMore = ref(false)

const selected = computed(() => (typeof route.query.group === 'string' ? route.query.group : null))

async function load() {
  error.value = ''
  items.value = null
  try {
    groups.value = await api.groups()
    const nameOf = (id: string) => groups.value.find((g) => g.id === id)?.name ?? 'A group'
    if (selected.value) {
      const page = await api.activity(selected.value, { limit: 30 })
      items.value = page.items.map((i) => ({ ...i, groupName: nameOf(selected.value!) }))
      nextBefore.value = page.nextBefore
    } else {
      // No cross-group feed in the API yet: merge each group's latest events.
      const pages = await Promise.all(groups.value.map((g) => api.activity(g.id, { limit: 20 })))
      items.value = pages
        .flatMap((page, i) => page.items.map((item) => ({ ...item, groupName: groups.value[i].name })))
        .sort((a, b) => b.occurredAt.localeCompare(a.occurredAt))
      nextBefore.value = null
    }
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Could not load activity.'
  }
}

async function loadMore() {
  if (!selected.value || !nextBefore.value || !items.value) return
  loadingMore.value = true
  try {
    const page = await api.activity(selected.value, { limit: 30, before: nextBefore.value })
    const name = groups.value.find((g) => g.id === selected.value)?.name ?? 'A group'
    items.value = [...items.value, ...page.items.map((i) => ({ ...i, groupName: name }))]
    nextBefore.value = page.nextBefore
  } finally {
    loadingMore.value = false
  }
}

onMounted(load)
watch(selected, load)

const days = computed(() => {
  const result: { label: string; rows: { item: ActivityItem; line: ReturnType<typeof describeActivity> }[] }[] = []
  for (const item of items.value ?? []) {
    const label = relativeDayLabel(item.occurredAt)
    let day = result[result.length - 1]
    if (!day || day.label !== label) result.push((day = { label, rows: [] }))
    day.rows.push({ item, line: describeActivity(item, me.id, item.groupName) })
  }
  return result
})

function choose(groupId: string | null) {
  router.replace({ query: groupId ? { group: groupId } : {} })
}
</script>

<template>
  <main class="page">
    <header class="hero">
      <h1>Activity</h1>
      <div class="chips" role="group" aria-label="Show activity from">
        <button type="button" class="chip" :aria-pressed="!selected" @click="choose(null)">All groups</button>
        <button
          v-for="g in groups"
          :key="g.id"
          type="button"
          class="chip"
          :aria-pressed="selected === g.id"
          @click="choose(g.id)"
        >
          {{ g.name }}
        </button>
      </div>
    </header>

    <p v-if="error" class="note note--warn error-banner" role="alert">{{ error }}</p>
    <template v-else-if="!items">
      <div v-for="n in 4" :key="n" class="skeleton" aria-hidden="true"></div>
    </template>
    <div v-else-if="items.length === 0" class="state">
      <strong>Nothing here yet</strong>
      <span>When someone adds an expense or records a payment, it shows up here.</span>
    </div>

    <section v-for="day in days" :key="day.label" class="section" :aria-label="day.label">
      <h2 class="day-label">{{ day.label }}</h2>
      <ul class="list">
        <li v-for="{ item, line } in day.rows" :key="item.id" class="row activity-row">
          <span class="avatar" :style="{ background: avatarColor(item.actor?.userId ?? item.id) }" aria-hidden="true">
            {{ initial(item.actor?.fullName ?? '?') }}
          </span>
          <span class="row__main">
            <span class="activity-row__title">{{ line.title }}</span>
            <span class="row__sub activity-row__sub">{{ line.detail }}</span>
          </span>
          <span class="row__end">
            <span v-if="line.amount" class="amount" :class="{ struck: line.struck }">{{ line.amount }}</span>
            <span class="activity-row__time">{{ timeLabel(item.occurredAt) }}</span>
          </span>
        </li>
      </ul>
    </section>

    <div v-if="nextBefore" class="section">
      <button type="button" class="btn btn--outline" :disabled="loadingMore" @click="loadMore">
        {{ loadingMore ? 'Loading…' : 'Show older activity' }}
      </button>
    </div>
  </main>
</template>

<style scoped>
.chips {
  display: flex;
  gap: 8px;
  overflow-x: auto;
  scrollbar-width: none;
}
.chip {
  min-height: 40px;
  padding: 0 16px;
  border-radius: 20px;
  border: 0;
  /* Chips sit on the periwinkle header, so they use header colours in both themes. */
  background: var(--hero-chip);
  color: var(--on-hero);
  font-size: 15px;
  font-weight: 500;
  white-space: nowrap;
  cursor: pointer;
}
.chip[aria-pressed='true'] {
  background: var(--hero-control);
  color: var(--on-hero-control);
  font-weight: 600;
}
.day-label {
  font-size: 15px;
  font-weight: 600;
  color: var(--text-muted);
}
.activity-row {
  cursor: default;
}
.activity-row__title {
  font-size: 16px;
  font-weight: 500;
}
.activity-row__sub {
  font-size: 13px;
}
.activity-row__time {
  font-size: 12px;
  color: var(--text-muted);
}
</style>
