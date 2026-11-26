import { describe, expect, it } from 'vitest'
import { addDays, mondayOf, todayIn, utcToZonedLocal, zonedToUtcIso } from '@/shared/time'

describe('time zone helpers', () => {
  it('converts organization-local time to UTC and back (Kolkata, +5:30)', () => {
    expect(zonedToUtcIso('2026-12-01T10:00', 'Asia/Kolkata')).toBe('2026-12-01T04:30:00.000Z')
    expect(utcToZonedLocal('2026-12-01T04:30:00Z', 'Asia/Kolkata')).toBe('2026-12-01T10:00')
  })

  it('handles a daylight-saving zone on both sides of the change (New York)', () => {
    expect(zonedToUtcIso('2026-07-01T09:00', 'America/New_York')).toBe('2026-07-01T13:00:00.000Z') // EDT -4
    expect(zonedToUtcIso('2026-12-01T09:00', 'America/New_York')).toBe('2026-12-01T14:00:00.000Z') // EST -5
  })

  it('knows "today" in the organization even when UTC is already tomorrow', () => {
    expect(todayIn('America/Los_Angeles', new Date('2026-12-02T03:00:00Z'))).toBe('2026-12-01')
    expect(todayIn('Asia/Kolkata', new Date('2026-12-01T20:00:00Z'))).toBe('2026-12-02')
  })

  it('date arithmetic across months', () => {
    expect(addDays('2026-11-30', 1)).toBe('2026-12-01')
    expect(mondayOf('2026-12-06')).toBe('2026-11-30') // Sunday → previous Monday
    expect(mondayOf('2026-11-30')).toBe('2026-11-30')
  })
})
