<script setup lang="ts">
import { useRoute } from 'vue-router'
import TabBar from './components/TabBar.vue'
import ToastHost from './components/ToastHost.vue'

const route = useRoute()
</script>

<template>
  <RouterView :key="route.path" />
  <TabBar v-if="route.meta.tabs" />
  <ToastHost />
</template>
