import { z } from 'zod'

export const invoiceStatuses = ['DRAFT', 'ISSUED', 'PARTIALLY_PAID', 'PAID', 'VOID'] as const
/** Methods the office can record by hand. ONLINE is recorded only by the online payment (D-082). */
export const paymentMethods = ['CASH', 'BANK_TRANSFER', 'UPI', 'CARD', 'CHEQUE', 'OTHER'] as const
const shownMethods = [...paymentMethods, 'ONLINE'] as const
const ref = z.object({ id: z.string(), name: z.string().nullish() })

export const lineSchema = z.object({
  position: z.number(), kind: z.enum(['PART', 'LABOUR', 'OTHER']), itemId: z.string().nullish(), description: z.string(),
  quantity: z.number(), unitPrice: z.number(), taxRate: z.number().nullish(), lineSubtotal: z.number(), lineTax: z.number(),
})
export type Line = z.infer<typeof lineSchema>

const money = {
  currency: z.string(), issueDate: z.string().nullish(), dueDate: z.string().nullish(), total: z.number(),
  amountPaid: z.number(), balanceDue: z.number(), overdue: z.boolean(),
}

export const portalInvoiceSummarySchema = z.object({ id: z.string(), number: z.string().nullish(), status: z.enum(invoiceStatuses), workOrderReference: z.string().nullish(), ...money })
export const portalInvoiceSchema = portalInvoiceSummarySchema.extend({
  subtotal: z.number(), taxTotal: z.number(), notes: z.string().nullish(), lines: z.array(lineSchema),
  payments: z.array(z.object({ amount: z.number(), method: z.enum(shownMethods), reference: z.string().nullish(), receivedOn: z.string() })),
})
export type PortalInvoice = z.infer<typeof portalInvoiceSchema>

export const invoiceSummarySchema = z.object({
  id: z.string(), number: z.string().nullish(), status: z.enum(invoiceStatuses), customer: ref, workOrder: ref.nullish(), ...money, version: z.number(),
})
export type InvoiceSummary = z.infer<typeof invoiceSummarySchema>
export const invoiceSchema = invoiceSummarySchema.extend({
  subtotal: z.number(), taxTotal: z.number(), notes: z.string().nullish(), lines: z.array(lineSchema),
  payments: z.array(z.object({
    id: z.string(), amount: z.number(), method: z.enum(shownMethods), reference: z.string().nullish(), receivedOn: z.string(),
    note: z.string().nullish(), recordedAt: z.string(), recordedBy: z.string().nullish(),
  })),
  issuedAt: z.string().nullish(), voidReason: z.string().nullish(), voidedAt: z.string().nullish(), createdAt: z.string(), updatedAt: z.string(),
})
export type Invoice = z.infer<typeof invoiceSchema>
