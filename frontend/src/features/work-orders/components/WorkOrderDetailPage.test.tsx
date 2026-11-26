import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { Route, Routes } from 'react-router'
import { describe, expect, it, vi } from 'vitest'
import { WorkOrderDetailPage } from '@/features/work-orders/components/WorkOrderDetailPage'
import { httpClient } from '@/shared/api/httpClient'
import { renderAs } from '@/test/render'

const wo = {
  id: 'w1', reference: 'WO-000007', serviceRequest: null, customer: { id: 'c1', name: 'Hotel Lakeview' }, asset: null,
  title: 'AC not cooling', description: 'Room 204', priority: 'HIGH', status: 'OPEN', scheduledStart: null, scheduledEnd: null,
  assignments: [{ technician: { id: 't1', name: 'Tara' }, status: 'ACCEPTED', declineReason: null, assignedAt: '2026-11-25T05:00:00Z' }],
  createdAt: '2026-11-25T05:00:00Z', version: 3,
}

const at = (route: string) =>
  renderAs(
    'MANAGER',
    <Routes>
      <Route path="/app/work-orders/:id" element={<WorkOrderDetailPage />} />
    </Routes>,
    route,
  )

describe('WorkOrderDetailPage', () => {
  it('schedules in the organization time zone and sends the UTC instant with the version', async () => {
    vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) => {
      if (url === '/v1/work-orders/w1') return { data: wo }
      return { data: [] } // available technicians
    })
    const put = vi.spyOn(httpClient, 'put').mockResolvedValue({ data: { ...wo, scheduledStart: '2026-12-01T04:30:00Z', scheduledEnd: '2026-12-01T06:30:00Z', version: 4 } })
    const user = userEvent.setup()
    at('/app/work-orders/w1')

    await user.click(await screen.findByRole('button', { name: 'Schedule' }))
    expect(screen.getByText(/Asia\/Kolkata/)).toBeInTheDocument()
    await user.type(screen.getByLabelText('Start'), '2026-12-01T10:00')
    await user.type(screen.getByLabelText('End'), '2026-12-01T12:00')
    await user.click(screen.getByRole('button', { name: 'Save visit time' }))

    // 10:00 in India (UTC+5:30) is 04:30 UTC
    expect(put).toHaveBeenCalledWith('/v1/work-orders/w1/schedule', { start: '2026-12-01T04:30:00.000Z', end: '2026-12-01T06:30:00.000Z', version: 3 })
  })

  it('says so when the work order belongs to nobody it can see', async () => {
    vi.spyOn(httpClient, 'get').mockRejectedValue({ isAxiosError: true, response: { status: 404, data: { status: 404, title: 'Not Found' } } })
    at('/app/work-orders/other-tenant-id')
    expect(await screen.findByText('This work order does not exist.')).toBeInTheDocument()
  })
})
