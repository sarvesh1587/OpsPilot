import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { RouterProvider } from 'react-router'
import { router } from '@/app/router'

// One QueryClient for the whole app = one shared cache of server data.
const queryClient = new QueryClient({
  defaultOptions: {
    queries: {
      retry: 1, // retry a failed request once, not 3 times (the default)
      refetchOnWindowFocus: false,
    },
  },
})

/** Wraps the app in every global provider (data cache, routing; auth comes later). */
export function AppProviders() {
  return (
    <QueryClientProvider client={queryClient}>
      <RouterProvider router={router} />
    </QueryClientProvider>
  )
}
