import { keepPreviousData, useQuery } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'
import { useInventoryMutation } from '@/features/inventory/api/inventory'

const ref = z.object({ id: z.string(), code: z.string(), name: z.string() })

export const supplierSchema = z.object({
  id: z.string(), name: z.string(), contactName: z.string().nullish(), email: z.string().nullish(), phone: z.string().nullish(),
  address: z.string().nullish(), taxId: z.string().nullish(), status: z.enum(['ACTIVE', 'INACTIVE']), version: z.number(),
})
export type Supplier = z.infer<typeof supplierSchema>

export const poStatuses = ['DRAFT', 'ORDERED', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CANCELLED'] as const
const supplierRef = z.object({ id: z.string(), name: z.string() })

export const poSummarySchema = z.object({
  id: z.string(), number: z.string(), supplier: supplierRef, warehouse: ref, status: z.enum(poStatuses), currency: z.string(),
  total: z.number(), expectedOn: z.string().nullish(), orderedAt: z.string().nullish(), createdAt: z.string(),
})
export type PurchaseOrderSummary = z.infer<typeof poSummarySchema>

export const poSchema = poSummarySchema.extend({
  notes: z.string().nullish(), cancelledAt: z.string().nullish(), updatedAt: z.string(), version: z.number(),
  lines: z.array(z.object({
    id: z.string(), item: ref, unit: z.string(), quantityOrdered: z.number(), quantityReceived: z.number(), remaining: z.number(),
    unitCost: z.number(), lineTotal: z.number(),
  })),
})
export type PurchaseOrder = z.infer<typeof poSchema>

export const suggestionSchema = z.object({
  warehouse: ref, item: ref, unit: z.string(), quantity: z.number(), reorderLevel: z.number(), onOrder: z.number(),
  suggested: z.number(), lastUnitCost: z.number().nullish(),
})
export type ReorderSuggestion = z.infer<typeof suggestionSchema>

export function useSuppliers(f: { q: string; status: string; page: number }) {
  return useQuery({
    queryKey: ['inventory', 'suppliers', f],
    queryFn: async () => pageSchema(supplierSchema).parse((await httpClient.get('/v1/purchasing/suppliers', {
      params: { q: f.q || undefined, status: f.status || undefined, page: f.page, size: 20 },
    })).data),
    placeholderData: keepPreviousData,
  })
}

export function useSupplierOptions() {
  return useQuery({
    queryKey: ['inventory', 'suppliers', 'options'],
    queryFn: async () => pageSchema(supplierSchema).parse((await httpClient.get('/v1/purchasing/suppliers', { params: { status: 'ACTIVE', size: 100 } })).data).content,
  })
}

export function usePurchaseOrders(f: { status: string; q: string; page: number }) {
  return useQuery({
    queryKey: ['inventory', 'purchase-orders', f],
    queryFn: async () => pageSchema(poSummarySchema).parse((await httpClient.get('/v1/purchasing/orders', {
      params: { status: f.status || undefined, q: f.q || undefined, page: f.page, size: 20 },
    })).data),
    placeholderData: keepPreviousData,
  })
}

export const usePurchaseOrder = (id: string) =>
  useQuery({ queryKey: ['inventory', 'purchase-orders', 'detail', id], queryFn: async () => poSchema.parse((await httpClient.get(`/v1/purchasing/orders/${id}`)).data) })

export const useReorderSuggestions = () =>
  useQuery({ queryKey: ['inventory', 'reorder'], queryFn: async () => z.array(suggestionSchema).parse((await httpClient.get('/v1/purchasing/reorder-suggestions')).data) })

export interface SupplierInput { name: string; contactName: string | null; email: string | null; phone: string | null; address: string | null; taxId: string | null }
export interface PoInput { supplierId: string; warehouseId: string; currency: string; expectedOn: string | null; notes: string | null; lines: { itemId: string; quantity: number; unitCost: number }[] }

export const useSaveSupplier = () =>
  useInventoryMutation(async ({ s, input, status }: { s?: Supplier; input: SupplierInput; status?: 'ACTIVE' | 'INACTIVE' }) =>
    supplierSchema.parse((s
      ? await httpClient.put(`/v1/purchasing/suppliers/${s.id}`, { ...input, status: status ?? s.status, version: s.version })
      : await httpClient.post('/v1/purchasing/suppliers', input)).data), (i) => (i.s ? 'Supplier saved' : 'Supplier added'))

export const useSavePurchaseOrder = () =>
  useInventoryMutation(async ({ po, input }: { po?: PurchaseOrder; input: PoInput }) =>
    poSchema.parse((po
      ? await httpClient.put(`/v1/purchasing/orders/${po.id}`, { ...input, version: po.version })
      : await httpClient.post('/v1/purchasing/orders', input)).data), (i) => (i.po ? 'Purchase order saved' : 'Draft purchase order created'))

export const usePoAction = () =>
  useInventoryMutation(async ({ po, action }: { po: PurchaseOrder; action: 'order' | 'cancel' }) =>
    poSchema.parse((await httpClient.post(`/v1/purchasing/orders/${po.id}/${action}`, { version: po.version })).data),
  (i) => (i.action === 'order' ? 'Marked as ordered' : 'Purchase order cancelled'))

export const useReceiveGoods = () =>
  useInventoryMutation(async ({ po, lines, note }: { po: PurchaseOrder; lines: { lineId: string; quantity: number }[]; note: string | null }) =>
    poSchema.parse((await httpClient.post(`/v1/purchasing/orders/${po.id}/receipts`, { lines, note })).data), 'Goods received into stock')
