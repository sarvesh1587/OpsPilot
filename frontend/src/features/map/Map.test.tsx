import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { describe, expect, it, vi } from 'vitest'
import type { Customer } from '@/features/customers/api/customers'
import { httpClient } from '@/shared/api/httpClient'
import { renderAs } from '@/test/render'
import { LocationShare } from './LocationShare'
import { directionsUrl, parsePoint } from './mapUtils'
import type { MapViewProps } from './MapView'
import { MyRoutePage } from './MyRoutePage'
import { OfficeMapPage } from './OfficeMapPage'
import { SitePinCard } from './SitePinCard'

// Leaflet needs a real browser; here the map is a list of its markers (the browser tests use the real one).
vi.mock('./MapView', () => ({
  MapView: ({ markers, label, onPick }: MapViewProps) => (
    <div role="region" aria-label={label}>
      {markers.map((m) => <span key={m.id} data-testid="marker">{m.kind}:{m.badge ?? ''}:{m.lat},{m.lng}</span>)}
      {onPick && <button onClick={() => onPick(19.1, 72.9)}>tap map</button>}
    </div>
  ),
}))

const stop = (n: number, title: string, lat: number | null, extra = {}) => ({
  workOrderId: `w${n}`, reference: `WO-00000${n}`, title, status: 'OPEN', priority: 'MEDIUM',
  scheduledStart: `2026-12-01T0${n + 3}:00:00Z`, scheduledEnd: `2026-12-01T0${n + 4}:00:00Z`,
  customer: { id: `c${n}`, name: `Site ${n}`, address: `Road ${n}, Mumbai`, phone: '+91 98200 00000', latitude: lat, longitude: lat == null ? null : 72.8 },
  technicians: [{ id: 't1', name: 'Tara Tech' }], ...extra,
})

describe('map helpers', () => {
  it('reads a point copied from Google Maps and refuses anything else', () => {
    expect(parsePoint('18.921984, 72.833015')).toEqual({ lat: 18.921984, lng: 72.833015 })
    expect(parsePoint(' 18.92 72.83 ')).toEqual({ lat: 18.92, lng: 72.83 })
    expect(parsePoint('95, 72')).toBeNull()
    expect(parsePoint('Apollo Bunder')).toBeNull()
  })

  it('builds directions by pin, else by address, with stops on the way', () => {
    expect(directionsUrl({ lat: 18.9, lng: 72.8 })).toContain('destination=18.9%2C72.8')
    expect(directionsUrl({ address: 'Road 1, Mumbai' }, ['19,72', 'Road 2'])).toContain('waypoints=19%2C72%7CRoad+2')
  })
})

describe('site pin (office)', () => {
  const customer = { id: 'c1', name: 'Hotel Taj', version: 4, latitude: null, longitude: null } as unknown as Customer

  it('pins the site from a pasted point and saves it with the customer version', async () => {
    const put = vi.spyOn(httpClient, 'put').mockResolvedValue({ data: {} })
    const user = userEvent.setup()
    renderAs('MANAGER', <SitePinCard customer={customer} />)
    expect(screen.getByText(/Not pinned yet/)).toBeInTheDocument()
    await user.type(screen.getByLabelText('Latitude, longitude'), '18.921984, 72.833015')
    await user.click(screen.getByRole('button', { name: 'Show on map' }))
    expect(screen.getByTestId('marker')).toHaveTextContent('pin::18.921984,72.833015')
    await user.click(screen.getByRole('button', { name: 'Save pin' }))
    expect(put).toHaveBeenCalledWith('/v1/customers/c1/location', { latitude: 18.921984, longitude: 72.833015, version: 4 })
  })

  it('a tap on the map moves the pin; a wrong point shows a hint', async () => {
    const user = userEvent.setup()
    renderAs('MANAGER', <SitePinCard customer={customer} />)
    await user.click(screen.getByRole('button', { name: 'tap map' }))
    expect(screen.getByTestId('marker')).toHaveTextContent('pin::19.1,72.9')
    await user.type(screen.getByLabelText('Latitude, longitude'), 'near the station')
    expect(screen.getByText('Write two numbers, like 18.92, 72.83')).toBeInTheDocument()
  })
})

describe('technician route and location', () => {
  it("lists the day's visits in order, with directions to each and the whole route", async () => {
    vi.spyOn(httpClient, 'get').mockImplementation(async (url: string) =>
      url === '/v1/technician/route'
        ? { data: { date: '2026-12-01', timeZone: 'Asia/Kolkata', stops: [stop(1, 'Chiller check', 18.9), stop(2, 'AC service', null), stop(3, 'Lift AC', 19.0)] } }
        : { data: { sharing: false } })
    renderAs('TECHNICIAN', <MyRoutePage />)
    const items = await screen.findAllByRole('listitem')
    expect(items.map((li) => within(li).getByRole('link', { name: /check|service|Lift/ }).textContent)).toEqual(['Chiller check', 'AC service', 'Lift AC'])
    expect(screen.getAllByTestId('marker').map((m) => m.textContent)).toEqual(['job:1:18.9,72.8', 'job:3:19,72.8']) // the unpinned site has no marker
    expect(within(items[1]!).getByText('No map pin yet: directions use the address.')).toBeInTheDocument()
    expect(within(items[1]!).getByRole('link', { name: 'Directions' })).toHaveAttribute('href', expect.stringContaining('destination=Road+2%2C+Mumbai'))
    expect(screen.getByRole('link', { name: 'Whole route in Google Maps' })).toHaveAttribute('href',
      expect.stringContaining('destination=19%2C72.8&travelmode=driving&waypoints=18.9%2C72.8%7CRoad+2%2C+Mumbai'))
  })

  it('shares the position (rounded, with accuracy) and stops on request', async () => {
    const getCurrentPosition = vi.fn((ok: PositionCallback) =>
      ok({ coords: { latitude: 19.0760901234, longitude: 72.8777, accuracy: 24.6 } } as GeolocationPosition))
    vi.stubGlobal('navigator', { ...navigator, geolocation: { getCurrentPosition, watchPosition: vi.fn(() => 7), clearWatch: vi.fn() } })
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: { sharing: false } })
    const put = vi.spyOn(httpClient, 'put').mockResolvedValue({ data: { sharing: true, recordedAt: '2026-12-01T05:30:00Z' } })
    const del = vi.spyOn(httpClient, 'delete').mockResolvedValue({ data: null })
    const user = userEvent.setup()
    renderAs('TECHNICIAN', <LocationShare />)

    await user.click(await screen.findByRole('button', { name: 'Share my location' }))
    expect(put).toHaveBeenCalledWith('/v1/technician/location', { latitude: 19.07609, longitude: 72.8777, accuracyMeters: 25 })
    expect(await screen.findByText('Sharing your location with the office')).toBeInTheDocument()
    expect(screen.getByText(/Last sent at 11:00/)).toBeInTheDocument()

    await user.click(screen.getByRole('button', { name: 'Stop sharing' }))
    expect(del).toHaveBeenCalledWith('/v1/technician/location')
    expect(await screen.findByText('Location not shared')).toBeInTheDocument()
    vi.unstubAllGlobals()
  })
})

describe('office map', () => {
  it('shows jobs and technicians, and names the sites that still need a pin', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({
      data: {
        date: '2026-12-01', timeZone: 'Asia/Kolkata', jobs: [stop(1, 'Chiller check', 18.9), stop(2, 'AC service', null, { status: 'COMPLETED' })],
        technicians: [{ id: 't1', name: 'Tara Tech', latitude: 19.08, longitude: 72.88, accuracyMeters: 10, recordedAt: new Date().toISOString() }],
      },
    })
    renderAs('MANAGER', <OfficeMapPage />)
    expect(await screen.findByRole('heading', { name: 'Jobs (2)' })).toBeInTheDocument()
    expect(screen.getAllByTestId('marker').map((m) => m.textContent)).toEqual(['job:1:18.9,72.8', 'tech:TT:19.08,72.88'])
    expect(screen.getByText(/1 site is not on the map yet/)).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Site 2' })).toHaveAttribute('href', '/app/customers/c2')
    expect(screen.getByText(/just now · within 10 m/)).toBeInTheDocument()
  })
})
