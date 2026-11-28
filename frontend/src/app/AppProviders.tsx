import { MutationCache, QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { isAxiosError } from 'axios'
import { RouterProvider } from 'react-router'
import { router } from '@/app/router'
import { AuthProvider } from '@/shared/auth/AuthProvider'
import { Toaster } from '@/shared/ui/Toaster'
import { showToast } from '@/shared/ui/toast'
import { t, useLang } from '@/shared/i18n/i18n'

// One QueryClient for the whole app = one shared cache of server data.
const queryClient = new QueryClient({
  // A mutation hook can say what to confirm (meta.success); errors stay next to the form that caused them.
  mutationCache: new MutationCache({
    onSuccess: (_data, variables, _ctx, mutation) => {
      const m = mutation.meta?.success as string | ((v: unknown) => string) | undefined
      if (m) showToast(t(typeof m === 'function' ? m(variables) : m))
    },
  }),
  defaultOptions: {
    queries: {
      // retry once for network hiccups, but never for 4xx: "forbidden" won't become "allowed" by asking again
      retry: (count, error) => count < 1 && !(isAxiosError(error) && (error.response?.status ?? 500) < 500),
      refetchOnWindowFocus: false,
    },
  },
})

/** Wraps the app in every global provider: data cache, session, routing. */
export function AppProviders() {
  // A language switch remounts the pages, so plain t() calls everywhere pick up the new language (D-080).
  const lang = useLang()
  return (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <RouterProvider key={lang} router={router} />
        <Toaster />
      </AuthProvider>
    </QueryClientProvider>
  )
}
