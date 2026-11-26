import { screen, within } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { SchedulePage } from '@/features/work-orders/components/SchedulePage'
import { httpClient } from '@/shared/api/httpClient'
import { page, renderAs } from '@/test/render'

describe('SchedulePage', () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date('2026-11-26T06:00:00Z')) // Thursday in India
  })
  afterEach(() => vi.useRealTimers())

  it('asks for the organization week and puts each visit under its technician and day', async () => {
    const get = vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) => {
      if (url === '/v1/users') return { data: page([{ id: 't1', fullName: 'Tara' }, { id: 't2', fullName: 'Vik' }]) }
      return {
        data: [
          { workOrderId: 'w1', reference: 'WO-1', title: 'AC service', priority: 'HIGH', status: 'OPEN', customer: { id: 'c1', name: 'Hotel Lakeview' },
            start: '2026-11-27T04:30:00Z', end: '2026-11-27T06:30:00Z', technicians: [{ id: 't1', name: 'Tara' }] },
          { workOrderId: 'w2', reference: 'WO-2', title: 'Lift check', priority: 'LOW', status: 'OPEN', customer: { id: 'c1', name: 'Hotel Lakeview' },
            start: '2026-11-24T04:30:00Z', end: '2026-11-24T05:30:00Z', technicians: [] },
        ],
      }
    })
    renderAs('ADMIN', <SchedulePage />)

    // Monday 23 Nov 00:00 in India is 22 Nov 18:30 UTC
    expect(get).toHaveBeenCalledWith('/v1/schedule', { params: { from: '2026-11-22T18:30:00.000Z', to: '2026-11-29T18:30:00.000Z' } })
    const tara = (await screen.findByRole('rowheader', { name: 'Tara' })).closest('tr')!
    const cells = within(tara).getAllByRole('cell')
    expect(within(cells[4]).getByRole('link', { name: /AC service/ })).toHaveAttribute('href', '/app/work-orders/w1') // Friday
    expect(within(screen.getByRole('rowheader', { name: 'Vik' }).closest('tr')!).queryAllByRole('link')).toHaveLength(0)
    const nobody = screen.getByRole('rowheader', { name: 'Nobody assigned' }).closest('tr')!
    expect(within(within(nobody).getAllByRole('cell')[1]).getByText('Lift check')).toBeInTheDocument() // Tuesday
  })
})
