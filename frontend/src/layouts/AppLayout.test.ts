import { describe, expect, it } from 'vitest'
import { navFor } from './AppLayout'

const paths = (role: Parameters<typeof navFor>[0]) => navFor(role).flatMap((g) => g.items.map((i) => i.to))

describe('navFor', () => {
  it('gives the office every work area, grouped', () => {
    const groups = navFor('MANAGER')
    expect(groups.map((g) => g.title).filter(Boolean)).toEqual(['Work', 'Customers', 'Money and stock', 'Team'])
    expect(paths('MANAGER')).toContain('/app/invoices')
  })

  it('keeps the technician and customer tab bars to five items or fewer and free of office pages', () => {
    for (const role of ['TECHNICIAN', 'CUSTOMER'] as const) {
      const p = paths(role)
      expect(p.length).toBeLessThanOrEqual(5)
      expect(p.some((x) => ['/app/work-orders', '/app/invoices', '/app/customers', '/app/employees'].includes(x))).toBe(false)
    }
  })

  it('shows the platform admin only organizations', () => {
    expect(paths('SUPER_ADMIN')).toEqual(['/platform'])
  })
})
