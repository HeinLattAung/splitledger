import { router } from 'expo-router'

/** Closes the current screen, or goes home when it was opened directly (a link, or a reload in the web preview). */
export function closeScreen() {
  if (router.canGoBack()) router.back()
  else router.replace('/')
}
