import { ref } from 'vue'

/** What the person picked. "system" follows the device's light or dark setting. */
export type ThemeChoice = 'system' | 'light' | 'dark'

export const THEME_STORAGE_KEY = 'splitledger.theme'

const systemDark = window.matchMedia('(prefers-color-scheme: dark)')

function readChoice(): ThemeChoice {
  const saved = localStorage.getItem(THEME_STORAGE_KEY)
  return saved === 'light' || saved === 'dark' ? saved : 'system'
}

/** The current choice, for settings screens to show and change. */
export const themeChoice = ref<ThemeChoice>(readChoice())

function apply() {
  const dark = themeChoice.value === 'dark' || (themeChoice.value === 'system' && systemDark.matches)
  document.documentElement.dataset.theme = dark ? 'dark' : 'light'
}

export function setTheme(choice: ThemeChoice) {
  themeChoice.value = choice
  if (choice === 'system') localStorage.removeItem(THEME_STORAGE_KEY)
  else localStorage.setItem(THEME_STORAGE_KEY, choice)
  apply()
}

/** Applies the saved theme and keeps "system" in step with the device. Call once at startup. */
export function initTheme() {
  apply()
  systemDark.addEventListener('change', apply)
}
