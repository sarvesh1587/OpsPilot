import { useQuery } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'

// Definitions of every number: D-043. Averages are null when there is nothing to average.
const n = z.number()
const avg = z.number().nullable()
const period = z.object({ from: z.string(), to: z.string(), timeZone: z.string() })

export const operationsSchema = z.object({
  period,
  serviceRequests: z.object({ received: n, approved: n, rejected: n, avgHoursToReview: avg }),
  workOrders: z.object({ created: n, completed: n, cancelledNow: n, openNow: n, inProgressNow: n, avgHoursOnSite: avg, avgHoursCreatedToCompleted: avg }),
})
export const techniciansSchema = z.object({
  period,
  technicians: z.array(z.object({ id: z.string(), name: z.string(), status: z.string(), jobsCompleted: n, avgHoursOnSite: avg, declined: n, activeJobsNow: n })),
})
export const revenueSchema = z.object({
  period,
  currencies: z.array(z.object({ currency: z.string(), invoicesIssued: n, invoiced: n, tax: n, collected: n, months: z.array(z.object({ month: z.string(), invoiced: n, collected: n })) })),
})
export const receivablesSchema = z.object({
  asOf: z.string(), timeZone: z.string(),
  currencies: z.array(z.object({ currency: z.string(), invoices: n, outstanding: n, notDue: n, days1To30: n, days31To60: n, days61To90: n, over90: n })),
})
export const inventoryReportSchema = z.object({
  period,
  warehouses: z.array(z.object({ id: z.string(), code: z.string(), name: z.string(), stockValue: n })),
  mostUsedParts: z.array(z.object({ itemId: z.string(), sku: z.string(), name: z.string(), unit: z.string(), quantityUsed: n, valueAtCurrentPrice: n })),
})

function report<T extends z.ZodType>(name: string, schema: T, from?: string, to?: string, enabled = true) {
  return {
    queryKey: ['reports', name, from, to],
    queryFn: async (): Promise<z.infer<T>> => schema.parse((await httpClient.get(`/v1/reports/${name}`, { params: from ? { from, to } : undefined })).data),
    enabled,
  }
}

export const useOperations = (from: string, to: string) => useQuery(report('operations', operationsSchema, from, to))
export const useTechnicianReport = (from: string, to: string) => useQuery(report('technicians', techniciansSchema, from, to))
export const useRevenue = (from: string, to: string) => useQuery(report('revenue', revenueSchema, from, to))
export const useReceivables = () => useQuery(report('receivables', receivablesSchema))
export const useInventoryReport = (from: string, to: string) => useQuery(report('inventory', inventoryReportSchema, from, to))
