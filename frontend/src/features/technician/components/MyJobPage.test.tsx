import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { MyJobPage } from '@/features/technician/components/MyJobPage'
import { httpClient } from '@/shared/api/httpClient'
import { page, renderAs } from '@/test/render'

const job = (over: object) => ({
  id: 'w1', reference: 'WO-000001', title: 'AC not cooling', description: 'Room 204', priority: 'HIGH', status: 'OPEN',
  customer: { id: 'c1', name: 'Hotel Lakeview', phone: '+91-9000000000', addressLine1: 'MG Road', city: 'Pune' },
  asset: null, scheduledStart: '2026-11-27T04:30:00Z', scheduledEnd: '2026-11-27T06:30:00Z', myAssignment: 'PENDING', teammates: [],
  ...over,
})
const open = () =>
  renderAs('TECHNICIAN', <Routes><Route path="/app/technician/jobs/:id" element={<MyJobPage />} /></Routes>, '/app/technician/jobs/w1')

describe('MyJobPage', () => {
  it('a new job can be accepted; time is shown in the organization zone and the phone number is a call link', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: job({}) })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: {} })
    const user = userEvent.setup()
    open()
    expect(await screen.findByText(/10:00/)).toBeInTheDocument() // 04:30Z in India
    expect(screen.getByRole('link', { name: /9000000000/ })).toHaveAttribute('href', 'tel:+91-9000000000')
    expect(screen.queryByRole('button', { name: /start work/ })).not.toBeInTheDocument()
    await user.click(screen.getByRole('button', { name: 'Accept job' }))
    expect(post).toHaveBeenCalledWith('/v1/technician/work-orders/w1/accept', undefined)
  })

  it('on site: records a part from the chosen store with only items in stock offered', async () => {
    vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) => {
      if (url === '/v1/technician/work-orders/w1') return { data: job({ status: 'IN_PROGRESS', myAssignment: 'ACCEPTED' }) }
      if (url === '/v1/technician/work-orders/w1/parts') return { data: { workOrderId: 'w1', reference: 'WO-000001', parts: [], total: 0 } }
      if (url === '/v1/inventory/warehouses')
        return { data: [{ id: 'van1', code: 'VAN1', name: 'Van 1', type: 'VAN', status: 'ACTIVE', version: 0 }, { id: 'old', code: 'OLD', name: 'Old store', type: 'WAREHOUSE', status: 'INACTIVE', version: 0 }] }
      const ref = (id: string, n: string) => ({ id, code: id.toUpperCase(), name: n })
      return {
        data: page([
          { warehouse: ref('van1', 'Van 1'), item: ref('flt', 'Air filter'), unit: 'pcs', quantity: 3, reorderLevel: 1, lowStock: false, updatedAt: 'x' },
          { warehouse: ref('van1', 'Van 1'), item: ref('gas', 'Refrigerant'), unit: 'kg', quantity: 0, reorderLevel: 1, lowStock: true, updatedAt: 'x' },
        ]),
      }
    })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({ data: { workOrderId: 'w1', reference: 'WO-000001', parts: [], total: 0 } })
    const user = userEvent.setup()
    open()
    await user.click(await screen.findByRole('button', { name: 'Add part' }))
    const from = screen.getByLabelText('Take it from')
    expect(screen.queryByRole('option', { name: /Old store/ })).not.toBeInTheDocument()
    await user.selectOptions(from, 'van1')
    await screen.findByRole('option', { name: /Air filter/ })
    expect(screen.queryByRole('option', { name: /Refrigerant/ })).not.toBeInTheDocument()
    await user.selectOptions(screen.getByLabelText('Part'), 'flt')
    await user.clear(screen.getByLabelText('Quantity'))
    await user.type(screen.getByLabelText('Quantity'), '2')
    await user.click(screen.getByRole('button', { name: 'Add to job' }))
    expect(post).toHaveBeenCalledWith('/v1/technician/work-orders/w1/parts', { warehouseId: 'van1', itemId: 'flt', quantity: 2 })
  })

  it('a job that is no longer yours shows a clear message', async () => {
    vi.spyOn(httpClient, 'get').mockRejectedValue({ isAxiosError: true, response: { status: 404, data: { status: 404 } } })
    open()
    expect(await screen.findByText(/not yours/)).toBeInTheDocument()
  })
})
