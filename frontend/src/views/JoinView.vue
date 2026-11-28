<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ApiError, api } from '../api/client'
import type { InvitePreview } from '../api/types'
import AppIcon from '../components/AppIcon.vue'
import { formatDayMonth } from '../lib/dates'
import { groupLook } from '../lib/overview'
import { showToast } from '../lib/toast'

const props = defineProps<{ code: string }>()
const router = useRouter()

const preview = ref<InvitePreview | null>(null)
const error = ref('')
const joining = ref(false)

onMounted(async () => {
  try {
    preview.value = await api.previewInvite(props.code)
    if (preview.value.alreadyMember) await router.replace(`/groups/${preview.value.groupId}`)
  } catch (e) {
    error.value =
      e instanceof ApiError && e.status === 404
        ? 'This invite link is invalid or has expired.'
        : 'Could not open this invite.'
  }
})

async function join() {
  joining.value = true
  try {
    const result = await api.acceptInvite(props.code)
    await router.replace(`/groups/${result.groupId}`)
    showToast({ message: `You joined ${result.groupName}.` })
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Could not join. Try again.'
  } finally {
    joining.value = false
  }
}
</script>

<template>
  <main class="join">
    <div class="join__top">
      <span class="wordmark">SplitLedger</span>
      <template v-if="preview">
        <span
          class="tile join__tile"
          :style="{ background: groupLook({ id: preview.groupId, name: preview.groupName }).tile }"
          aria-hidden="true"
        >
          <AppIcon
            :path="groupLook({ id: preview.groupId, name: preview.groupName }).icon"
            :size="36"
            :stroke-width="1.8"
          />
        </span>
        <p class="join__invited">{{ preview.invitedBy }} invited you to</p>
        <h1>{{ preview.groupName }}</h1>
      </template>
      <h1 v-else-if="error" class="join__error">That link doesn't work</h1>
    </div>

    <section class="join__sheet">
      <template v-if="preview">
        <dl class="join__facts">
          <div>
            <dt>People</dt>
            <dd>{{ preview.memberCount }}</dd>
          </div>
          <div>
            <dt>Link works until</dt>
            <dd>{{ formatDayMonth(preview.expiresAt) }}</dd>
          </div>
        </dl>
        <p class="join__text">
          Once you join, you'll see the group's expenses and who owes whom, and you can add your own.
        </p>
        <button type="button" class="btn btn--primary btn--block" :disabled="joining" @click="join">
          {{ joining ? 'Joining…' : `Join ${preview.groupName}` }}
        </button>
        <RouterLink to="/" class="btn btn--link join__later">Not now</RouterLink>
      </template>
      <template v-else-if="error">
        <p class="join__text">{{ error }} Ask whoever sent it for a new link.</p>
        <RouterLink to="/" class="btn btn--primary btn--block">Go to your groups</RouterLink>
      </template>
      <div v-else class="skeleton" aria-hidden="true"></div>
    </section>
  </main>
</template>

<style scoped>
.join {
  min-height: 100dvh;
  background: var(--hero);
  color: var(--on-hero);
  display: flex;
  flex-direction: column;
}
.join__top {
  padding: 48px 24px 28px;
  display: flex;
  flex-direction: column;
  align-items: center;
  text-align: center;
  gap: 14px;
}
.join__tile {
  width: 72px;
  height: 72px;
  border-radius: 24px;
  margin-top: 18px;
  border: 4px solid var(--surface);
}
.join__invited {
  font-size: 18px;
}
.join__top h1 {
  font-size: 38px;
  line-height: 1.05;
  margin-top: -6px;
}
.join__error {
  font-size: 28px;
  margin-top: 24px;
}
.join__sheet {
  margin-top: auto;
  background: var(--surface);
  color: var(--text);
  border-radius: var(--radius-sheet) var(--radius-sheet) 0 0;
  padding: 24px 24px 32px;
  display: flex;
  flex-direction: column;
  gap: 16px;
}
.join__facts {
  margin: 0;
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 10px;
  text-align: center;
}
.join__facts div {
  padding: 12px 6px;
  border-radius: 16px;
  background: var(--sun-soft);
}
.join__facts dt {
  font-size: 13px;
  color: var(--text-muted);
}
.join__facts dd {
  margin: 2px 0 0;
  font-size: 20px;
  font-weight: 700;
}
.join__text {
  font-size: 16px;
  line-height: 1.45;
  color: var(--text-muted);
}
.join__later {
  align-self: center;
}
</style>
