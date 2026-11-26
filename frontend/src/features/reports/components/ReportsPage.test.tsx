import { screen } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { ReportsPage } from '@/features/reports/components/ReportsPage'
import { httpClient } from '@/shared/api/httpClient'
import { renderAs } from '@/test/render'

const period = { from: '2026-11-01', to: '2026-11-26', timeZone: 'Asia/Kolkata' }

describe('ReportsPage', () => {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'] })
    vi.setSystemTime(new Date('2026-11-25T20:00:00Z')) // already 26 Nov in India
  })
  afterEach(() => vi.useRealTimers())

  it('asks for this month in the organization zone and shows the server numbers as they are', async () => {
    const get = vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) => {
      if (url.endsWith('operations'))
        return { data: { period, serviceRequests: { received: 3, approved: 2, rejected: 1, avgHoursToReview: 0.5 }, workOrders: { created: 4, completed: 1, cancelledNow: 0, openNow: 2, inProgressNow: 1, avgHoursOnSite: null, avgHoursCreatedToCompleted: 26.25 } } }
      if (url.endsWith('technicians')) return { data: { period, technicians: [] } }
      if (url.endsWith('revenue')) return { data: { period, currencies: [] } }
      if (url.endsWith('receivables')) return { data: { asOf: '2026-11-26', timeZone: 'Asia/Kolkata', currencies: [] } }
      return { data: { period, warehouses: [], mostUsedParts: [] } }
    })
    renderAs('MANAGER', <ReportsPage />)
    expect(await screen.findByText('30 min')).toBeInTheDocument() // 0.5 h to review
    expect(screen.getByText('26.3 h')).toBeInTheDocument()
    expect(screen.getAllByText('–').length).toBeGreaterThan(0) // no average on site: shown as a dash, not 0
    expect(get).toHaveBeenCalledWith('/v1/reports/operations', { params: { from: '2026-11-01', to: '2026-11-26' } })
    expect(await screen.findByText('No invoices issued in this period.')).toBeInTheDocument()
  })
})
