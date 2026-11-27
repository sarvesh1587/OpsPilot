import { Plus, Search } from 'lucide-react'
import { useState } from 'react'
import { Link, useNavigate } from 'react-router'
import { useCreateParam } from '@/shared/useCreateParam'
import { useCreateCustomer, useCustomers } from '@/features/customers/api/customers'
import { CustomerForm } from '@/features/customers/components/CustomerForm'
import { actionErrorMessage, toProblem } from '@/shared/api/problem'
import { Alert, Button } from '@/shared/ui/forms'
import { Dialog, Pager, SelectField, StatusBadge } from '@/shared/ui/overlay'
import { useDebounced } from '@/shared/useDebounced'
import { LoadingRows } from '@/shared/ui/Skeleton'
import { ExportButton } from '@/shared/ui/ExportButton'

export function CustomersPage() {
  const [search, setSearch] = useState('')
  const q = useDebounced(search.trim())
  const [filter, setFilter] = useState({ type: '', status: 'ACTIVE', page: 0 })
  const [lastQ, setLastQ] = useState(q)
  if (q !== lastQ) {
    // new search text: back to the first page (adjusting state during render, as React recommends)
    setLastQ(q)
    setFilter({ ...filter, page: 0 })
  }
  const { data, isPending, isError, error } = useCustomers({ ...filter, q })
  const [creating, setCreating] = useCreateParam()
  const create = useCreateCustomer()
  const navigate = useNavigate()

  return (
    <div className="space-y-4">
      <div className="flex flex-wrap items-end justify-between gap-3">
        <div>
          <h1 className="text-2xl font-bold">Customers</h1>
          <p className="text-sm text-fg-2">Businesses and people you service.</p>
        </div>
        <div className="flex gap-2">
          <ExportButton name="customers" />
          <Button onClick={() => setCreating(true)}>
            <Plus className="h-4 w-4" aria-hidden /> New customer
          </Button>
        </div>
      </div>

      <div className="flex flex-wrap items-end gap-3">
        <label className="flex min-w-56 flex-1 flex-col gap-1 text-sm font-medium text-fg">
          Search
          <span className="relative">
            <Search className="absolute left-2 top-2.5 h-4 w-4 text-fg-3" aria-hidden />
            <input
              type="search"
              value={search}
              onChange={(e) => setSearch(e.target.value)}
              placeholder="Customer name"
              className="field pl-8 font-normal"
            />
          </span>
        </label>
        <SelectField
          label="Type"
          value={filter.type}
          onChange={(type) => setFilter({ ...filter, type, page: 0 })}
          options={[
            { value: '', label: 'All types' },
            { value: 'BUSINESS', label: 'Business' },
            { value: 'INDIVIDUAL', label: 'Individual' },
          ]}
        />
        <SelectField
          label="Status"
          value={filter.status}
          onChange={(status) => setFilter({ ...filter, status, page: 0 })}
          options={[
            { value: 'ACTIVE', label: 'Active' },
            { value: 'INACTIVE', label: 'Inactive' },
            { value: '', label: 'All' },
          ]}
        />
      </div>

      {isPending && <LoadingRows />}
      {isError && <Alert tone="error">{toProblem(error).detail}</Alert>}
      {data && data.content.length === 0 && (
        <p className="rounded-[10px] border border-dashed border-line-strong bg-surface/50 px-6 py-10 text-center text-fg-2">
          {q ? `No customers match "${q}".` : 'No customers yet.'}
        </p>
      )}
      {data && data.content.length > 0 && (
        <ul className="divide-y divide-line rounded-lg border border-line bg-surface">
          {data.content.map((c) => (
            <li key={c.id}>
              <Link to={`/app/customers/${c.id}`} className="flex items-center gap-3 px-4 py-3 hover:bg-surface-2">
                <span className="min-w-0 flex-1">
                  <span className="block truncate font-medium">{c.name}</span>
                  <span className="block truncate text-sm text-fg-2">
                    {[c.type === 'BUSINESS' ? 'Business' : 'Individual', c.city, c.phone].filter(Boolean).join(' · ')}
                  </span>
                </span>
                <StatusBadge status={c.status} />
              </Link>
            </li>
          ))}
        </ul>
      )}
      {data && <Pager page={filter.page} totalPages={data.page.totalPages} onChange={(page) => setFilter({ ...filter, page })} />}

      <Dialog open={creating} onClose={() => { setCreating(false); create.reset() }} title="New customer">
        {create.isError && <Alert tone="error">{actionErrorMessage(create.error)}</Alert>}
        <CustomerForm
          submitLabel="Create customer"
          busy={create.isPending}
          onSubmit={(input) => create.mutate(input, { onSuccess: (c) => navigate(`/app/customers/${c.id}`) })}
        />
      </Dialog>
    </div>
  )
}
