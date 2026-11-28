import { createRouter, createWebHistory } from 'vue-router'
import { setUnauthorizedHandler } from './api/client'
import { auth } from './auth'

declare module 'vue-router' {
  interface RouteMeta {
    /** Reachable without signing in. */
    public?: boolean
    /** Shows the bottom menu bar. */
    tabs?: boolean
  }
}

export const router = createRouter({
  history: createWebHistory(),
  scrollBehavior: () => ({ top: 0 }),
  routes: [
    { path: '/signin', component: () => import('./views/SignInView.vue'), meta: { public: true } },
    { path: '/', component: () => import('./views/GroupsView.vue'), meta: { tabs: true } },
    { path: '/groups/:id', component: () => import('./views/GroupView.vue'), props: true, meta: { tabs: true } },
    { path: '/activity', component: () => import('./views/ActivityView.vue'), meta: { tabs: true } },
    { path: '/payments', component: () => import('./views/PaymentsView.vue'), meta: { tabs: true } },
    { path: '/profile', component: () => import('./views/ProfileView.vue'), meta: { tabs: true } },
    { path: '/join/:code', component: () => import('./views/JoinView.vue'), props: true },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
})

router.beforeEach((to) => {
  if (!to.meta.public && !auth.isSignedIn.value) {
    // An invite link opened while signed out: sign up or log in first, then come straight back.
    return {
      path: '/signin',
      query: { redirect: to.fullPath, ...(to.path.startsWith('/join') ? { mode: 'register' } : {}) },
    }
  }
  if (to.path === '/signin' && auth.isSignedIn.value) return '/'
})

setUnauthorizedHandler(() => {
  router.replace({ path: '/signin', query: { expired: '1', redirect: router.currentRoute.value.fullPath } })
})
