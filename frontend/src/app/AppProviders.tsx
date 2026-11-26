import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { isAxiosError } from 'axios'
import { RouterProvider } from 'react-router'
import { router } from '@/app/router'
import { AuthProvider } from '@/shared/auth/AuthProvider'

// One QueryClient for the whole app = one shared cache of server data.
const queryClient = new QueryClient({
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
  return (
    <QueryClientProvider client={queryClient}>
      <AuthProvider>
        <RouterProvider router={router} />
      </AuthProvider>
    </QueryClientProvider>
  )
}
