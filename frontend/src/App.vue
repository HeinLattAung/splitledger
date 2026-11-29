<script setup lang="ts">
import { useRoute } from 'vue-router'
import AppIntro from './components/AppIntro.vue'
import TabBar from './components/TabBar.vue'
import ToastHost from './components/ToastHost.vue'
import WakingNotice from './components/WakingNotice.vue'

const route = useRoute()
</script>

<template>
  <div class="shell" :class="{ 'shell--tabs': route.meta.tabs }">
    <RouterView :key="route.path" />
  </div>
  <TabBar v-if="route.meta.tabs" />
  <ToastHost />
  <WakingNotice />
  <AppIntro />
</template>
