import { useSyncExternalStore } from 'react'

export interface Toast {
  id: number
  text: string
  tone: 'success' | 'error'
}

// A tiny store outside React: anything (a mutation callback, a component) can push a toast without a context.
let toasts: Toast[] = []
let nextId = 1
const listeners = new Set<() => void>()
const emit = () => listeners.forEach((l) => l())

export function showToast(text: string, tone: Toast['tone'] = 'success', ms = 4000) {
  const t = { id: nextId++, text, tone }
  toasts = [...toasts.slice(-2), t] // at most three on screen
  emit()
  setTimeout(() => dismissToast(t.id), ms)
}

export function dismissToast(id: number) {
  toasts = toasts.filter((t) => t.id !== id)
  emit()
}

export function useToasts() {
  return useSyncExternalStore(
    (l) => {
      listeners.add(l)
      return () => listeners.delete(l)
    },
    () => toasts,
  )
}

/** What a mutation hook puts in `meta.success`: fixed text, or text built from what was sent. */
export type SuccessMessage<I> = string | ((input: I) => string)

declare module '@tanstack/react-query' {
  interface Register {
    mutationMeta: { success?: SuccessMessage<never> }
  }
}
