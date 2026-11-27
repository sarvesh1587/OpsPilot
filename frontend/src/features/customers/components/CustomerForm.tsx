import { zodResolver } from '@hookform/resolvers/zod'
import { useForm } from 'react-hook-form'
import { z } from 'zod'
import type { Customer, CustomerInput } from '@/features/customers/api/customers'
import { Button, TextField } from '@/shared/ui/forms'

const opt = (max: number) => z.string().trim().max(max, `At most ${max} characters`)
const schema = z.object({
  type: z.enum(['BUSINESS', 'INDIVIDUAL']),
  name: z.string().trim().min(1, 'Enter a name').max(200),
  email: z.union([z.literal(''), z.string().trim().email('Enter a valid email address')]),
  phone: opt(30),
  addressLine1: opt(200),
  addressLine2: opt(200),
  city: opt(100),
  state: opt(100),
  postalCode: opt(20),
  countryCode: z.union([z.literal(''), z.string().trim().regex(/^[A-Za-z]{2}$/, 'Two letters, e.g. IN')]),
  notes: opt(2000),
  taxId: opt(30),
})
type Values = z.infer<typeof schema>

const blank = (s: string) => (s.trim() === '' ? null : s.trim())

/** Create and edit share one form. Empty fields are sent as null (PUT replaces everything). */
export function CustomerForm({ initial, submitLabel, busy, onSubmit }: {
  initial?: Customer
  submitLabel: string
  busy: boolean
  onSubmit: (input: CustomerInput) => void
}) {
  const { register, handleSubmit, formState: { errors } } = useForm<Values>({
    resolver: zodResolver(schema),
    defaultValues: {
      type: initial?.type ?? 'BUSINESS',
      name: initial?.name ?? '',
      email: initial?.email ?? '',
      phone: initial?.phone ?? '',
      addressLine1: initial?.addressLine1 ?? '',
      addressLine2: initial?.addressLine2 ?? '',
      city: initial?.city ?? '',
      state: initial?.state ?? '',
      postalCode: initial?.postalCode ?? '',
      countryCode: initial?.countryCode ?? 'IN',
      notes: initial?.notes ?? '',
      taxId: initial?.taxId ?? '',
    },
  })
  const submit = handleSubmit((v) =>
    onSubmit({
      type: v.type,
      name: v.name.trim(),
      email: blank(v.email),
      phone: blank(v.phone),
      addressLine1: blank(v.addressLine1),
      addressLine2: blank(v.addressLine2),
      city: blank(v.city),
      state: blank(v.state),
      postalCode: blank(v.postalCode),
      countryCode: blank(v.countryCode)?.toUpperCase() ?? null,
      notes: blank(v.notes),
      taxId: blank(v.taxId)?.toUpperCase() ?? null,
    }),
  )

  return (
    <form onSubmit={submit} noValidate className="space-y-3">
      <fieldset className="flex gap-4 text-sm">
        <legend className="mb-1 font-medium text-fg">Type</legend>
        <label className="flex items-center gap-2">
          <input type="radio" value="BUSINESS" {...register('type')} /> Business
        </label>
        <label className="flex items-center gap-2">
          <input type="radio" value="INDIVIDUAL" {...register('type')} /> Individual
        </label>
      </fieldset>
      <TextField label="Name" error={errors.name?.message} {...register('name')} />
      <div className="grid gap-3 sm:grid-cols-2">
        <TextField label="Email" type="email" error={errors.email?.message} {...register('email')} />
        <TextField label="Phone" type="tel" error={errors.phone?.message} {...register('phone')} />
      </div>
      <TextField label="Address" error={errors.addressLine1?.message} {...register('addressLine1')} />
      <TextField label="Address line 2" error={errors.addressLine2?.message} {...register('addressLine2')} />
      <div className="grid gap-3 sm:grid-cols-4">
        <TextField label="City" error={errors.city?.message} {...register('city')} />
        <TextField label="State" error={errors.state?.message} {...register('state')} />
        <TextField label="Postal code" error={errors.postalCode?.message} {...register('postalCode')} />
        <TextField label="Country" error={errors.countryCode?.message} {...register('countryCode')} />
      </div>
      <TextField label="GSTIN / tax number (printed on invoices)" autoCapitalize="characters" className="font-mono" error={errors.taxId?.message} {...register('taxId')} />
      <div className="space-y-1">
        <label htmlFor="notes" className="block text-sm font-medium text-fg">
          Internal notes (not shown to the customer)
        </label>
        <textarea id="notes" rows={3} className="field" {...register('notes')} />
      </div>
      <Button type="submit" loading={busy} className="w-full">
        {submitLabel}
      </Button>
    </form>
  )
}
