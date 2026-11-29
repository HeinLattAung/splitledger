<script setup lang="ts">
import { computed, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ApiError, api } from '../api/client'
import { auth } from '../auth'
import { CURRENCIES } from '../lib/currencies'

const route = useRoute()
const router = useRouter()

const mode = ref<'login' | 'register'>(route.query.mode === 'register' ? 'register' : 'login')
const form = reactive({ fullName: '', email: '', password: '', defaultCurrency: 'EUR' })
const errors = reactive<Record<string, string>>({})
const formError = ref(route.query.expired ? 'Your session ended. Log in again to carry on.' : '')
const busy = ref(false)
const showPassword = ref(false)

const isRegister = computed(() => mode.value === 'register')

function switchMode() {
  mode.value = isRegister.value ? 'login' : 'register'
  formError.value = ''
  Object.keys(errors).forEach((k) => delete errors[k])
}

async function submit() {
  busy.value = true
  formError.value = ''
  Object.keys(errors).forEach((k) => delete errors[k])
  try {
    const response = isRegister.value
      ? await api.register({ ...form, email: form.email.trim(), fullName: form.fullName.trim() })
      : await api.login({ email: form.email.trim(), password: form.password })
    auth.signIn(response)
    const redirect =
      typeof route.query.redirect === 'string' && route.query.redirect.startsWith('/') ? route.query.redirect : '/'
    await router.replace(redirect)
  } catch (e) {
    if (e instanceof ApiError) {
      Object.assign(errors, e.fieldErrors)
      formError.value = Object.keys(e.fieldErrors).length ? '' : e.message
    } else {
      formError.value = 'Something went wrong. Try again.'
    }
  } finally {
    busy.value = false
  }
}
</script>

<template>
  <main class="signin">
    <div class="signin__intro">
      <span class="wordmark">SplitLedger</span>
      <h1>Share costs with friends without the awkward maths.</h1>
      <p class="signin__lead">Add what everyone paid. SplitLedger works out who owes whom, in the fewest payments.</p>
      <div class="signin__cards" aria-hidden="true">
        <div class="signin__card signin__card--a">
          <span class="avatar" style="background: var(--tile-blue)">T</span>
          <span>Thura owes you</span>
          <b class="owed">€56.66</b>
        </div>
        <div class="signin__card signin__card--b">
          <span class="avatar" style="background: var(--tile-mint)">S</span>
          <span>You owe Sam</span>
          <b class="owe">€12.40</b>
        </div>
        <div class="signin__card signin__card--c">
          <span class="avatar" style="background: var(--tile-sun)">✓</span>
          <span>Lisbon trip settled in 3 payments</span>
          <b></b>
        </div>
      </div>
    </div>

    <form class="signin__form" novalidate @submit.prevent="submit">
      <h2>{{ isRegister ? 'Create your account' : 'Welcome back' }}</h2>

      <div v-if="isRegister" class="field">
        <label for="si-name">Your name</label>
        <input id="si-name" v-model="form.fullName" class="input" autocomplete="name" maxlength="100" />
        <span v-if="errors.fullName" class="field__error">Name {{ errors.fullName }}</span>
      </div>
      <div class="field">
        <label for="si-email">Email</label>
        <input id="si-email" v-model="form.email" class="input" type="email" autocomplete="email" />
        <span v-if="errors.email" class="field__error">Email {{ errors.email }}</span>
      </div>
      <div class="field">
        <label for="si-password">Password</label>
        <div class="password">
          <input
            id="si-password"
            v-model="form.password"
            class="input password__input"
            :type="showPassword ? 'text' : 'password'"
            :autocomplete="isRegister ? 'new-password' : 'current-password'"
            autocapitalize="off"
            spellcheck="false"
          />
          <button
            type="button"
            class="password__toggle"
            aria-controls="si-password"
            :aria-label="showPassword ? 'Hide password' : 'Show password'"
            @click="showPassword = !showPassword"
          >
            {{ showPassword ? 'Hide' : 'Show' }}
          </button>
        </div>
        <span v-if="isRegister && !errors.password" class="section__hint">At least 8 characters</span>
        <span v-if="errors.password" class="field__error">Password {{ errors.password }}</span>
      </div>
      <div v-if="isRegister" class="field">
        <label for="si-currency">Your usual currency</label>
        <select id="si-currency" v-model="form.defaultCurrency" class="input">
          <option v-for="c in CURRENCIES" :key="c.code" :value="c.code">{{ c.code }} – {{ c.name }}</option>
        </select>
      </div>

      <p v-if="formError" class="note note--warn" role="alert">{{ formError }}</p>

      <button type="submit" class="btn btn--primary btn--block" :disabled="busy">
        {{ busy ? 'One moment…' : isRegister ? 'Create account' : 'Log in' }}
      </button>
      <p class="signin__switch">
        {{ isRegister ? 'Already have an account?' : 'New to SplitLedger?' }}
        <button type="button" class="btn btn--link" @click="switchMode">
          {{ isRegister ? 'Log in' : 'Create an account' }}
        </button>
      </p>
    </form>
  </main>
</template>

<style scoped>
.signin {
  min-height: 100dvh;
  background: var(--hero);
  color: var(--on-hero);
  display: flex;
  flex-direction: column;
}
.signin__intro {
  padding: 48px 24px 28px;
  display: flex;
  flex-direction: column;
  gap: 18px;
}
.signin__intro h1 {
  font-size: 32px;
  line-height: 1.12;
  font-weight: 700;
}
.signin__lead {
  font-size: 17px;
  line-height: 1.45;
  max-width: 34em;
}
.signin__cards {
  display: flex;
  flex-direction: column;
  gap: 8px;
}
.signin__card {
  display: grid;
  grid-template-columns: 34px 1fr auto;
  align-items: center;
  gap: 10px;
  background: var(--surface);
  color: var(--text);
  border-radius: 16px;
  padding: 10px 12px;
  font-size: 15px;
  max-width: 320px;
}
.signin__card .avatar {
  width: 34px;
  height: 34px;
}
.signin__card b {
  font-size: 17px;
}
.signin__card--a {
  transform: rotate(-1.5deg);
}
.signin__card--b {
  transform: rotate(1.2deg);
  margin-left: 28px;
}
/* The third card only fits on wide screens. */
.signin__card--c {
  display: none;
  transform: rotate(-0.8deg);
  margin-left: 8px;
}
.signin__form {
  margin-top: auto;
  background: var(--surface);
  color: var(--text);
  border-radius: var(--radius-sheet) var(--radius-sheet) 0 0;
  padding: 26px 24px 32px;
  display: flex;
  flex-direction: column;
  gap: 14px;
}
.signin__form h2 {
  font-size: 22px;
  font-weight: 700;
}
.password {
  position: relative;
}
.password__input {
  padding-right: 76px;
}
.password__toggle {
  position: absolute;
  top: 5px;
  right: 5px;
  bottom: 5px;
  min-width: 62px;
  padding: 0 12px;
  border: 0;
  border-radius: 12px;
  background: transparent;
  color: var(--accent);
  font: inherit;
  font-size: 15px;
  font-weight: 600;
  cursor: pointer;
}
.password__toggle:hover {
  background: var(--field-line);
}
.password__toggle:focus-visible {
  outline: 3px solid var(--accent);
  outline-offset: 0;
}
.signin__switch {
  text-align: center;
  font-size: 15px;
  color: var(--text-muted);
}
.signin__switch .btn--link {
  min-height: 0;
  font-size: 15px;
  font-weight: 600;
}

/* Tablets: keep the form a comfortable width instead of stretching edge to edge. */
@media (min-width: 600px) {
  .signin__intro {
    padding: 56px max(24px, calc((100% - 560px) / 2)) 36px;
  }
  .signin__form {
    padding: 32px max(24px, calc((100% - 440px) / 2)) 40px;
  }
}

/* Wide screens: the periwinkle story on the left, the form centred on the right. */
@media (min-width: 900px) {
  .signin {
    display: grid;
    grid-template-columns: minmax(0, 1.1fr) minmax(0, 1fr);
  }
  .signin__intro {
    justify-content: center;
    gap: 24px;
    padding: 64px clamp(40px, 6vw, 96px);
  }
  .signin__intro .wordmark {
    font-size: 22px;
  }
  .signin__intro h1 {
    font-size: clamp(40px, 4vw, 56px);
    line-height: 1.05;
    max-width: 12em;
  }
  .signin__lead {
    font-size: 19px;
  }
  .signin__cards {
    gap: 12px;
    margin-top: 12px;
  }
  .signin__card {
    max-width: 380px;
    padding: 14px 16px;
    font-size: 16px;
    border-radius: 18px;
    box-shadow: 0 10px 30px -18px rgba(45, 30, 79, 0.45);
  }
  .signin__card--c {
    display: grid;
  }
  .signin__form {
    margin: 0;
    border-radius: 0;
    justify-content: center;
    padding: 64px max(48px, calc((100% - 400px) / 2));
    gap: 16px;
  }
  .signin__form h2 {
    font-size: 30px;
    margin-bottom: 4px;
  }
}
</style>
