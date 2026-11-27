import { useQuery } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'

export interface SearchHit {
  group: 'Customers' | 'Equipment' | 'Service requests' | 'Work orders' | 'Invoices'
  label: string
  detail?: string
  to: string
}

const page = <T extends z.ZodType>(row: T) => z.object({ content: z.array(row) })
const named = z.object({ name: z.string().nullish() }).nullish()

/**
 * One box, five lists. Each call is the normal list endpoint with ?q=, so the server still applies the tenant from
 * the token and the caller's role; the palette can't find anything the pages couldn't show.
 */
const sources: { group: SearchHit['group']; url: string; parse: (data: unknown) => Omit<SearchHit, 'group'>[] }[] = [
  {
    group: 'Customers',
    url: '/v1/customers',
    parse: (d) => page(z.object({ id: z.string(), name: z.string(), city: z.string().nullish() })).parse(d).content
      .map((c) => ({ label: c.name, detail: c.city ?? undefined, to: `/app/customers/${c.id}` })),
  },
  {
    group: 'Work orders',
    url: '/v1/work-orders',
    parse: (d) => page(z.object({ id: z.string(), reference: z.string(), title: z.string(), customer: named })).parse(d).content
      .map((w) => ({ label: `${w.reference} ${w.title}`, detail: w.customer?.name ?? undefined, to: `/app/work-orders/${w.id}` })),
  },
  {
    group: 'Service requests',
    url: '/v1/service-requests',
    parse: (d) => page(z.object({ id: z.string(), reference: z.string(), title: z.string(), customer: named })).parse(d).content
      .map((r) => ({ label: `${r.reference} ${r.title}`, detail: r.customer?.name ?? undefined, to: `/app/service-requests/${r.id}` })),
  },
  {
    group: 'Equipment',
    url: '/v1/assets',
    parse: (d) => page(z.object({ id: z.string(), name: z.string(), customer: named })).parse(d).content
      .map((a) => ({ label: a.name, detail: a.customer?.name ?? undefined, to: `/app/assets/${a.id}` })),
  },
  {
    group: 'Invoices',
    url: '/v1/invoices',
    parse: (d) => page(z.object({ id: z.string(), number: z.string().nullish(), customer: named })).parse(d).content
      .map((i) => ({ label: i.number ?? 'Draft invoice', detail: i.customer?.name ?? undefined, to: `/app/invoices/${i.id}` })),
  },
]

export function useSearch(q: string) {
  return useQuery({
    queryKey: ['search', q],
    enabled: q.length >= 2,
    staleTime: 10_000,
    queryFn: async ({ signal }) => {
      // allSettled: one list failing (e.g. a parse error) must not hide the others
      const results = await Promise.allSettled(
        sources.map(async (s) => s.parse((await httpClient.get(s.url, { params: { q, size: 5 }, signal })).data).map((h) => ({ ...h, group: s.group }))),
      )
      return results.flatMap((r) => (r.status === 'fulfilled' ? r.value : []))
    },
  })
}
