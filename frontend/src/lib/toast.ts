import { reactive } from 'vue'

interface Toast {
  message: string
  actionLabel?: string
  action?: () => void | Promise<void>
}

export const toastState = reactive<{ current: Toast | null }>({ current: null })
let timer: ReturnType<typeof setTimeout> | undefined

/** Shows a short confirmation, optionally with one action such as "Undo". */
export function showToast(toast: Toast, durationMs = 6000) {
  clearTimeout(timer)
  toastState.current = toast
  timer = setTimeout(() => (toastState.current = null), durationMs)
}

export function dismissToast() {
  clearTimeout(timer)
  toastState.current = null
}
