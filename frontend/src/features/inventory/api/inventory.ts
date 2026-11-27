import type { SuccessMessage } from '@/shared/ui/toast'
import { keepPreviousData, useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { z } from 'zod'
import { httpClient } from '@/shared/api/httpClient'
import { pageSchema } from '@/shared/api/page'

// Quantities and prices arrive as JSON numbers (BigDecimal on the server). They are only displayed and sent back,
// never added up here, so floating point can't creep into stored values.
const ref = z.object({ id: z.string(), code: z.string(), name: z.string() })

export const itemSchema = z.object({
  id: z.string(), sku: z.string(), name: z.string(), unit: z.string(), unitPrice: z.number(), reorderLevel: z.number().nullish(),
  status: z.enum(['ACTIVE', 'INACTIVE']), createdAt: z.string(), updatedAt: z.string(), version: z.number(),
})
export type Item = z.infer<typeof itemSchema>

export const warehouseSchema = z.object({
  id: z.string(), code: z.string(), name: z.string(), type: z.enum(['WAREHOUSE', 'VAN']), address: z.string().nullish(),
  status: z.enum(['ACTIVE', 'INACTIVE']), version: z.number(),
})
export type Warehouse = z.infer<typeof warehouseSchema>

export const stockLevelSchema = z.object({
  warehouse: ref, item: ref, unit: z.string(), quantity: z.number(), reorderLevel: z.number().nullish(), lowStock: z.boolean(), updatedAt: z.string(),
})
export type StockLevel = z.infer<typeof stockLevelSchema>

export const movementSchema = z.object({
  id: z.string(),
  type: z.enum(['RECEIPT', 'ADJUSTMENT', 'TRANSFER_OUT', 'TRANSFER_IN', 'ISSUE_TO_WORK_ORDER', 'RETURN_FROM_WORK_ORDER']),
  warehouse: ref, item: ref, quantityChange: z.number(), balanceAfter: z.number(), workOrderId: z.string().nullish(),
  transferId: z.string().nullish(), note: z.string().nullish(), createdBy: z.string().nullish(), createdAt: z.string(),
})
export type Movement = z.infer<typeof movementSchema>

export const jobPartsSchema = z.object({
  workOrderId: z.string(), reference: z.string(),
  parts: z.array(z.object({ item: ref, unit: z.string(), quantity: z.number(), unitPrice: z.number(), lineTotal: z.number() })),
  total: z.number(),
})
export type JobParts = z.infer<typeof jobPartsSchema>

export function useWarehouses() {
  return useQuery({
    queryKey: ['inventory', 'warehouses'],
    queryFn: async () => z.array(warehouseSchema).parse((await httpClient.get('/v1/inventory/warehouses')).data),
  })
}

export interface StockFilter { warehouseId: string; itemId: string; lowStock: boolean; page: number }

export function useStock(f: StockFilter, enabled = true) {
  return useQuery({
    queryKey: ['inventory', 'stock', f],
    queryFn: async () =>
      pageSchema(stockLevelSchema).parse(
        (await httpClient.get('/v1/inventory/stock', {
          params: { warehouseId: f.warehouseId || undefined, itemId: f.itemId || undefined, lowStock: f.lowStock || undefined, page: f.page, size: 50 },
        })).data,
      ),
    placeholderData: keepPreviousData,
    enabled,
  })
}

export function useItems(f: { q: string; status: string; page: number }) {
  return useQuery({
    queryKey: ['inventory', 'items', f],
    queryFn: async () =>
      pageSchema(itemSchema).parse(
        (await httpClient.get('/v1/inventory/items', { params: { q: f.q || undefined, status: f.status || undefined, page: f.page, size: 20, sort: 'sku,asc' } })).data,
      ),
    placeholderData: keepPreviousData,
  })
}

export function useMovements(f: { itemId: string; warehouseId: string; type: string; page: number }) {
  return useQuery({
    queryKey: ['inventory', 'movements', f],
    queryFn: async () =>
      pageSchema(movementSchema).parse(
        (await httpClient.get('/v1/inventory/movements', {
          params: { itemId: f.itemId || undefined, warehouseId: f.warehouseId || undefined, type: f.type || undefined, page: f.page, size: 20 },
        })).data,
      ),
    placeholderData: keepPreviousData,
  })
}

/** Any stock change: refresh every inventory view (stock, ledger, parts on jobs). */
export function useInventoryMutation<I, O>(fn: (i: I) => Promise<O>, success?: SuccessMessage<I>) {
  const qc = useQueryClient()
  return useMutation({
    meta: { success }, mutationFn: fn,
    onSuccess: () => {
      void qc.invalidateQueries({ queryKey: ['inventory'] })
      void qc.invalidateQueries({ queryKey: ['parts'] })
    },
  })
}

/** Active items for dropdowns (first 200 by SKU). */
export function useItemOptions() {
  return useQuery({
    queryKey: ['inventory', 'items', 'options'],
    queryFn: async () =>
      pageSchema(itemSchema).parse((await httpClient.get('/v1/inventory/items', { params: { status: 'ACTIVE', size: 200, sort: 'sku,asc' } })).data).content,
  })
}

export interface ItemInput { sku: string; name: string; unit: string; unitPrice: number; reorderLevel: number | null }
export interface WarehouseInput { code: string; name: string; type: 'WAREHOUSE' | 'VAN'; address: string | null }

export const useSaveItem = () =>
  useInventoryMutation(async ({ item, input, status }: { item?: Item; input: ItemInput; status?: 'ACTIVE' | 'INACTIVE' }) =>
    itemSchema.parse(
      (item
        ? await httpClient.put(`/v1/inventory/items/${item.id}`, { ...input, status: status ?? item.status, version: item.version })
        : await httpClient.post('/v1/inventory/items', input)
      ).data,
    ), (i) => (i.item ? 'Item saved' : 'Item added')
  )

export const useSaveWarehouse = () =>
  useInventoryMutation(async ({ w, input, status }: { w?: Warehouse; input: WarehouseInput; status?: 'ACTIVE' | 'INACTIVE' }) =>
    warehouseSchema.parse(
      (w
        ? await httpClient.put(`/v1/inventory/warehouses/${w.id}`, { ...input, status: status ?? w.status, version: w.version })
        : await httpClient.post('/v1/inventory/warehouses', input)
      ).data,
    ), (i) => (i.w ? 'Store saved' : 'Store added')
  )

export type StockMove =
  | { kind: 'receipt'; warehouseId: string; itemId: string; quantity: number; note: string | null }
  | { kind: 'adjustment'; warehouseId: string; itemId: string; quantityChange: number; reason: string }
  | { kind: 'transfer'; fromWarehouseId: string; toWarehouseId: string; itemId: string; quantity: number; note: string | null }

export const useStockMove = () =>
  useInventoryMutation(async ({ kind, ...body }: StockMove) =>
    z.object({ movements: z.array(movementSchema) }).parse((await httpClient.post(`/v1/inventory/${kind}s`, body)).data), (i) => ({ receipt: 'Stock received', transfer: 'Stock moved', adjustment: 'Stock adjusted' })[i.kind]
  )
