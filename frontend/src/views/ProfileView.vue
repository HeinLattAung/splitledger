<script setup lang="ts">
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import { auth } from '../auth'
import AppIcon from '../components/AppIcon.vue'
import EditProfileSheet from '../components/EditProfileSheet.vue'
import SegmentedControl from '../components/SegmentedControl.vue'
import { icons } from '../components/icons'
import GroupSpending from '../components/profile/GroupSpending.vue'
import MyMoney from '../components/profile/MyMoney.vue'
import { initial } from '../lib/overview'
import { setTheme, themeChoice, type ThemeChoice } from '../lib/theme'

const router = useRouter()
// Computed, so a saved profile edit shows here straight away.
const me = computed(() => auth.user!)
const editing = ref(false)

const VIEWS = [
  { value: 'money', label: 'My money' },
  { value: 'groups', label: 'Group spending' },
] as const
const view = ref<(typeof VIEWS)[number]['value']>('money')

const THEMES: { value: ThemeChoice; label: string }[] = [
  { value: 'system', label: 'Automatic' },
  { value: 'light', label: 'Light' },
  { value: 'dark', label: 'Dark' },
]

function signOut() {
  auth.signOut()
  router.replace('/signin')
}
</script>

<template>
  <main class="page">
    <header class="hero">
      <div class="profile-head">
        <span class="profile-avatar" aria-hidden="true">{{ initial(me.fullName) }}</span>
        <div class="profile-head__text">
          <h1 class="clamp-2">{{ me.fullName }}</h1>
          <p>{{ me.email }}</p>
        </div>
        <button type="button" class="icon-btn" aria-label="Edit profile" @click="editing = true">
          <AppIcon :path="icons.edit" :size="20" :stroke-width="2.2" />
        </button>
        <button type="button" class="icon-btn" aria-label="Log out" @click="signOut">
          <AppIcon :path="icons.logout" :size="22" />
        </button>
      </div>
      <SegmentedControl v-model="view" :options="VIEWS" label="Show" />
    </header>

    <MyMoney v-if="view === 'money'" :key="me.defaultCurrency" />
    <GroupSpending v-else :key="me.defaultCurrency" />

    <EditProfileSheet v-if="editing" @close="editing = false" />

    <section class="section appearance" aria-labelledby="appearance">
      <h2 id="appearance" class="appearance__title">Appearance</h2>
      <SegmentedControl
        :model-value="themeChoice"
        :options="THEMES"
        label="Colour theme"
        class="appearance__control"
        @update:model-value="setTheme"
      />
      <p class="section__hint">Automatic follows your device's light or dark setting.</p>
    </section>
  </main>
</template>

<style scoped>
.appearance {
  display: flex;
  flex-direction: column;
  gap: 10px;
}
.appearance__title {
  font-size: 22px;
  font-weight: 700;
}
.appearance__control {
  max-width: 420px;
  background: var(--surface-sunken);
}
.profile-head {
  display: flex;
  align-items: center;
  gap: 14px;
}
.profile-avatar {
  width: 60px;
  height: 60px;
  border-radius: 30px;
  background: var(--accent);
  border: 3px solid var(--surface);
  color: var(--on-accent);
  display: grid;
  place-items: center;
  font-size: 24px;
  font-weight: 700;
  flex: none;
}
.profile-head__text {
  flex: 1;
  min-width: 0;
}
.profile-head__text h1 {
  font-size: 24px;
}
.profile-head__text p {
  font-size: 15px;
  margin-top: 2px;
  overflow: hidden;
  text-overflow: ellipsis;
}
</style>
