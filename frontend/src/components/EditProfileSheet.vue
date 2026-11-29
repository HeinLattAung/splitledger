<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { ApiError, api } from '../api/client'
import { auth } from '../auth'
import { CURRENCIES } from '../lib/currencies'
import { showToast } from '../lib/toast'
import BottomSheet from './BottomSheet.vue'

/** Change your name, email and usual currency, or your password. */
const emit = defineEmits<{ close: [] }>()
const me = auth.user!

const details = reactive({
  fullName: me.fullName,
  email: me.email,
  defaultCurrency: me.defaultCurrency,
  currentPassword: '',
})
const detailErrors = ref<Record<string, string>>({})
const detailError = ref('')
const savingDetails = ref(false)
const emailChanged = computed(() => details.email.trim().toLowerCase() !== me.email)
const currencyChanged = computed(() => details.defaultCurrency !== me.defaultCurrency)
const detailsChanged = computed(
  () => details.fullName.trim() !== me.fullName || emailChanged.value || currencyChanged.value,
)

async function saveDetails() {
  savingDetails.value = true
  detailErrors.value = {}
  detailError.value = ''
  try {
    const response = await api.updateProfile({
      fullName: details.fullName.trim(),
      email: details.email.trim(),
      defaultCurrency: details.defaultCurrency,
      currentPassword: emailChanged.value ? details.currentPassword : undefined,
    })
    auth.signIn(response)
    showToast({ message: 'Profile saved.' })
    emit('close')
  } catch (e) {
    if (e instanceof ApiError) {
      detailErrors.value = e.fieldErrors
      detailError.value = Object.keys(e.fieldErrors).length ? '' : e.message
    } else {
      detailError.value = 'Could not save. Check your connection and try again.'
    }
  } finally {
    savingDetails.value = false
  }
}

const password = reactive({ current: '', next: '' })
const passwordErrors = ref<Record<string, string>>({})
const passwordError = ref('')
const savingPassword = ref(false)

async function savePassword() {
  savingPassword.value = true
  passwordErrors.value = {}
  passwordError.value = ''
  try {
    await api.changePassword({ currentPassword: password.current, newPassword: password.next })
    password.current = ''
    password.next = ''
    showToast({ message: 'Password changed.' })
  } catch (e) {
    if (e instanceof ApiError) {
      passwordErrors.value = e.fieldErrors
      passwordError.value = Object.keys(e.fieldErrors).length ? '' : e.message
    } else {
      passwordError.value = 'Could not change it. Check your connection and try again.'
    }
  } finally {
    savingPassword.value = false
  }
}
</script>

<template>
  <BottomSheet title="Edit profile" @close="emit('close')">
    <form class="edit" novalidate @submit.prevent="saveDetails">
      <div class="field">
        <label for="ep-name">Your name</label>
        <input id="ep-name" v-model="details.fullName" class="input" autocomplete="name" maxlength="100" />
        <span v-if="detailErrors.fullName" class="field__error">Name {{ detailErrors.fullName }}</span>
      </div>
      <div class="field">
        <label for="ep-email">Email</label>
        <input id="ep-email" v-model="details.email" class="input" type="email" autocomplete="email" />
        <span v-if="detailErrors.email" class="field__error">Email {{ detailErrors.email }}</span>
      </div>
      <div v-if="emailChanged" class="field">
        <label for="ep-current">Current password</label>
        <input
          id="ep-current"
          v-model="details.currentPassword"
          class="input"
          type="password"
          autocomplete="current-password"
        />
        <span v-if="detailErrors.currentPassword" class="field__error"
          >Current password {{ detailErrors.currentPassword }}</span
        >
        <span v-else class="section__hint">You sign in with your email, so confirm it's you.</span>
      </div>
      <div class="field">
        <label for="ep-currency">Your usual currency</label>
        <select id="ep-currency" v-model="details.defaultCurrency" class="input">
          <option v-for="c in CURRENCIES" :key="c.code" :value="c.code">{{ c.code }} – {{ c.name }}</option>
        </select>
        <span v-if="currencyChanged" class="section__hint">
          New entries in My money use {{ details.defaultCurrency }}; its totals count entries in that currency. Groups
          keep their own currency.
        </span>
      </div>
      <p v-if="detailError" class="note note--warn" role="alert">{{ detailError }}</p>
      <button type="submit" class="btn btn--primary btn--block" :disabled="!detailsChanged || savingDetails">
        {{ savingDetails ? 'Saving…' : 'Save changes' }}
      </button>
    </form>

    <form class="edit edit--password" novalidate @submit.prevent="savePassword">
      <h3 class="edit__title">Change password</h3>
      <div class="field">
        <label for="ep-old">Current password</label>
        <input id="ep-old" v-model="password.current" class="input" type="password" autocomplete="current-password" />
        <span v-if="passwordErrors.currentPassword" class="field__error"
          >Current password {{ passwordErrors.currentPassword }}</span
        >
      </div>
      <div class="field">
        <label for="ep-new">New password</label>
        <input id="ep-new" v-model="password.next" class="input" type="password" autocomplete="new-password" />
        <span v-if="passwordErrors.newPassword" class="field__error"
          >New password {{ passwordErrors.newPassword }}</span
        >
        <span v-else class="section__hint">At least 8 characters</span>
      </div>
      <p v-if="passwordError" class="note note--warn" role="alert">{{ passwordError }}</p>
      <button
        type="submit"
        class="btn btn--outline btn--block"
        :disabled="!password.current || password.next.length < 8 || savingPassword"
      >
        {{ savingPassword ? 'Changing…' : 'Change password' }}
      </button>
    </form>
  </BottomSheet>
</template>

<style scoped>
.edit {
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.edit--password {
  margin-top: 10px;
  padding-top: 18px;
  border-top: 1px solid var(--line);
}
.edit__title {
  font-size: 18px;
  font-weight: 700;
}
</style>
