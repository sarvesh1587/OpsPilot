import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { MyJobsPage } from '@/features/technician/components/MyJobsPage'
import { PortalEquipmentPage } from '@/features/portal/components/PortalEquipmentPage'
import { httpClient } from '@/shared/api/httpClient'
import { page, renderAs } from '@/test/render'
import { hi } from './hi'
import { setLang, t } from './i18n'
import { LanguageSwitch } from './LanguageSwitch'

afterEach(() => setLang('en'))

describe('Hindi and English (D-080)', () => {
  it('translates by the English text, fills variables, and falls back to English when a sentence has no Hindi yet', () => {
    expect(t('My jobs')).toBe('My jobs')
    setLang('hi')
    expect(t('My jobs')).toBe('मेरे जॉब')
    expect(t('{n} new jobs need your answer', { n: 3 })).toBe('3 नए जॉब पर आपका जवाब चाहिए')
    expect(t('A sentence nobody translated')).toBe('A sentence nobody translated')
    expect(document.documentElement.lang).toBe('hi')
  })

  it('keeps every {variable} of the English text in the Hindi text', () => {
    for (const [en, hindi] of Object.entries(hi)) {
      const vars = (s: string) => (s.match(/\{\w+\}/g) ?? []).sort().join()
      expect(vars(hindi), en).toBe(vars(en))
    }
  })

  it('switching saves the choice on the account and the screen changes language', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: page([]) })
    const put = vi.spyOn(httpClient, 'put').mockResolvedValue({
      data: { id: 'me', fullName: 'Tara Tech', email: 'tara@x.in', role: 'TECHNICIAN', language: 'hi', tenant: { id: 't1', code: 'demo', name: 'Demo', timeZone: 'Asia/Kolkata' } },
    })
    renderAs('TECHNICIAN', <><LanguageSwitch /><MyJobsPage /></>)
    expect(screen.getByRole('heading', { name: 'My jobs' })).toBeInTheDocument()

    await userEvent.setup().click(screen.getByRole('button', { name: /Switch to Hindi/ }))

    expect(put).toHaveBeenCalledWith('/v1/auth/me/language', { language: 'hi' })
    expect(await screen.findByRole('heading', { name: 'मेरे जॉब' })).toBeInTheDocument()
    expect(screen.getByRole('tab', { name: 'करना है' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: /Switch to English/ })).toBeInTheDocument()
  })

  it('customer portal pages and status labels show in Hindi', async () => {
    setLang('hi')
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: [{ id: 'a1', name: 'Lobby AC', category: 'HVAC', status: 'RETIRED' }] })
    renderAs('CUSTOMER', <PortalEquipmentPage />)
    expect(screen.getByRole('heading', { name: 'आपके उपकरण' })).toBeInTheDocument()
    expect(await screen.findByText('हटाया गया')).toBeInTheDocument() // the RETIRED badge
    expect(screen.getByText('Lobby AC')).toBeInTheDocument() // the customer's own data is never translated
  })
})
