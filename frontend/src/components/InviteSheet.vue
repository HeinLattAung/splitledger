<script setup lang="ts">
import { computed, ref } from 'vue'
import { ApiError, api } from '../api/client'
import type { GroupDetail, InviteCreated } from '../api/types'
import { formatDayMonth } from '../lib/dates'
import { showToast } from '../lib/toast'
import AppIcon from './AppIcon.vue'
import BottomSheet from './BottomSheet.vue'
import { icons } from './icons'

const props = defineProps<{ group: GroupDetail }>()
const emit = defineEmits<{ close: []; memberAdded: [] }>()

const days = ref(7)
const invite = ref<InviteCreated | null>(null)
const busy = ref(false)
const error = ref('')
const copied = ref(false)

const link = computed(() => (invite.value ? window.location.origin + invite.value.joinPath : ''))
const canShare = typeof navigator !== 'undefined' && 'share' in navigator

async function createLink() {
  busy.value = true
  error.value = ''
  try {
    invite.value = await api.createInvite(props.group.id, days.value)
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Could not make a link. Try again.'
  } finally {
    busy.value = false
  }
}

async function copy() {
  await navigator.clipboard.writeText(link.value)
  copied.value = true
  setTimeout(() => (copied.value = false), 2000)
}

async function share() {
  await navigator.share({ title: `Join ${props.group.name} on SplitLedger`, url: link.value }).catch(() => {})
}

async function stopLink() {
  if (!invite.value) return
  busy.value = true
  try {
    await api.revokeInvite(props.group.id, invite.value.id)
    invite.value = null
    showToast({ message: 'Link stopped. It no longer works.' })
  } catch (e) {
    error.value = e instanceof ApiError ? e.message : 'Could not stop the link. Try again.'
  } finally {
    busy.value = false
  }
}

// Adding someone who already has an account, by email.
const email = ref('')
const emailError = ref('')
async function addByEmail() {
  emailError.value = ''
  try {
    const member = await api.addMember(props.group.id, email.value.trim())
    showToast({ message: `${member.fullName} is now in ${props.group.name}.` })
    email.value = ''
    emit('memberAdded')
  } catch (e) {
    emailError.value =
      e instanceof ApiError
        ? e.fieldErrors.email
          ? `Email ${e.fieldErrors.email}`
          : e.message
        : 'Could not add them. Try again.'
  }
}
</script>

<template>
  <BottomSheet title="Invite people" @close="emit('close')">
    <div class="invite-intro note--sun note">
      <span class="tile" style="background: var(--tile-pink)"
        ><AppIcon :path="icons.link" :size="26" :stroke-width="1.8"
      /></span>
      <p>
        Anyone with a link and a SplitLedger account can join <strong>{{ group.name }}</strong> and see its expenses.
      </p>
    </div>

    <template v-if="!invite">
      <div class="field">
        <label for="inv-days">Link works for</label>
        <select id="inv-days" v-model.number="days" class="input">
          <option :value="1">1 day</option>
          <option :value="7">7 days</option>
          <option :value="30">30 days</option>
        </select>
      </div>
      <button type="button" class="btn btn--primary btn--block" :disabled="busy" @click="createLink">
        {{ busy ? 'Making a link…' : 'Make an invite link' }}
      </button>
    </template>

    <template v-else>
      <div class="field">
        <label for="inv-link">Your invite link</label>
        <input
          id="inv-link"
          class="input"
          :value="link"
          readonly
          @focus="($event.target as HTMLInputElement).select()"
        />
        <span class="section__hint">Works until {{ formatDayMonth(invite.expiresAt) }}</span>
      </div>
      <div class="grid-2">
        <button type="button" class="btn btn--primary btn--block" @click="copy">
          {{ copied ? 'Copied' : 'Copy link' }}
        </button>
        <button v-if="canShare" type="button" class="btn btn--outline btn--block" @click="share">Share</button>
      </div>
      <div>
        <button type="button" class="btn btn--link owe" :disabled="busy" @click="stopLink">Stop this link</button>
        <p class="section__hint">It stops working right away. People who already joined stay in the group.</p>
      </div>
    </template>

    <p v-if="error" class="note note--warn" role="alert">{{ error }}</p>

    <form class="invite-email" @submit.prevent="addByEmail">
      <div class="field">
        <label for="inv-email">Or add someone who already has an account</label>
        <input
          id="inv-email"
          v-model="email"
          class="input"
          type="email"
          autocomplete="email"
          placeholder="their@email.com"
        />
        <span v-if="emailError" class="field__error">{{ emailError }}</span>
      </div>
      <button type="submit" class="btn btn--outline" :disabled="!email.trim()">Add to group</button>
    </form>
  </BottomSheet>
</template>

<style scoped>
.invite-intro {
  display: grid;
  grid-template-columns: 52px minmax(0, 1fr);
  gap: 14px;
  align-items: center;
  padding: 14px;
  border-radius: 20px;
}
.invite-email {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding-top: 14px;
  border-top: 1px solid var(--line);
}
.invite-email .btn {
  align-self: flex-start;
}
</style>
