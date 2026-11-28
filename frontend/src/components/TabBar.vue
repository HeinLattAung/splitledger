<script setup lang="ts">
import { useRoute } from 'vue-router'
import AppIcon from './AppIcon.vue'
import { icons } from './icons'

const route = useRoute()

const tabs = [
  { to: '/', label: 'Groups', icon: icons.groups, matches: (p: string) => p === '/' || p.startsWith('/groups') },
  { to: '/activity', label: 'Activity', icon: icons.activity, matches: (p: string) => p.startsWith('/activity') },
  { to: '/payments', label: 'Payments', icon: icons.payments, matches: (p: string) => p.startsWith('/payments') },
  { to: '/profile', label: 'Profile', icon: icons.profile, matches: (p: string) => p.startsWith('/profile') },
]
</script>

<template>
  <nav class="tabbar" aria-label="Main">
    <RouterLink to="/" class="tabbar__brand" active-class="" exact-active-class="">SplitLedger</RouterLink>
    <RouterLink
      v-for="tab in tabs"
      :key="tab.to"
      :to="tab.to"
      active-class=""
      exact-active-class=""
      :class="{ 'router-link-active': tab.matches(route.path) }"
      :aria-current="tab.matches(route.path) ? 'page' : undefined"
    >
      <AppIcon :path="tab.icon" />
      {{ tab.label }}
    </RouterLink>
  </nav>
</template>
