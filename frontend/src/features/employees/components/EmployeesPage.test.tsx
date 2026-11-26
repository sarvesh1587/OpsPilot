import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeAll, describe, expect, it, vi } from 'vitest'
import { EmployeesPage } from '@/features/employees/components/EmployeesPage'
import { httpClient } from '@/shared/api/httpClient'
import { page, renderAs } from '@/test/render'

const tara = {
  id: 't1', fullName: 'Tara Singh', email: 'tara@x.in', phone: null, role: 'TECHNICIAN', status: 'ACTIVE',
  lastLoginAt: null, createdAt: '2026-11-20T10:00:00Z', version: 0,
}

beforeAll(() => {
  // jsdom has no <dialog> methods
  HTMLDialogElement.prototype.showModal ??= function (this: HTMLDialogElement) { this.open = true }
  HTMLDialogElement.prototype.close ??= function (this: HTMLDialogElement) { this.open = false }
})

describe('EmployeesPage', () => {
  it('shows staff to a manager, read-only', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: page([tara]) })
    renderAs('MANAGER', <EmployeesPage />)
    expect(await screen.findByText('Tara Singh')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: /Invite employee/ })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Manage' })).not.toBeInTheDocument()
  })

  it('lets an admin invite and shows the one-time link once', async () => {
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: page([tara]) })
    const post = vi.spyOn(httpClient, 'post').mockResolvedValue({
      data: {
        employee: { ...tara, id: 'n1', fullName: 'Arjun Das', email: 'arjun@x.in', status: 'INVITED' },
        invitation: { setupUrl: 'http://localhost:5173/accept-invitation#token=abc', expiresAt: '2026-11-29T10:00:00Z' },
      },
    })
    const user = userEvent.setup()
    renderAs('ADMIN', <EmployeesPage />)
    await user.click(await screen.findByRole('button', { name: /Invite employee/ }))
    const dialog = screen.getByRole('dialog')
    await user.type(within(dialog).getByLabelText('Full name'), 'Arjun Das')
    await user.type(within(dialog).getByLabelText('Email'), 'arjun@x.in')
    await user.click(within(dialog).getByRole('button', { name: 'Send invitation' }))

    expect(await within(dialog).findByLabelText('Setup link')).toHaveValue('http://localhost:5173/accept-invitation#token=abc')
    expect(post).toHaveBeenCalledWith('/v1/users', { fullName: 'Arjun Das', email: 'arjun@x.in', phone: null, role: 'TECHNICIAN' })
  })

  it('shows the business rule from the server, e.g. the last active admin', async () => {
    const admin = { ...tara, id: 'a1', fullName: 'Only Admin', role: 'ADMIN' }
    vi.spyOn(httpClient, 'get').mockResolvedValue({ data: page([admin]) })
    const { AxiosError, AxiosHeaders } = await import('axios')
    const config = { headers: new AxiosHeaders() }
    vi.spyOn(httpClient, 'put').mockRejectedValue(
      new AxiosError('x', '422', config as never, null, {
        config: config as never, status: 422, statusText: '', headers: {},
        data: { code: 'BUSINESS_RULE_VIOLATION', detail: 'The organization must keep at least one active admin' },
      }),
    )
    const user = userEvent.setup()
    renderAs('ADMIN', <EmployeesPage />)
    await user.click(await screen.findByRole('button', { name: 'Manage' }))
    const dialog = screen.getByRole('dialog')
    await user.selectOptions(within(dialog).getByLabelText('Role'), 'MANAGER')
    await user.click(within(dialog).getByRole('button', { name: 'Save changes' }))
    expect(await within(dialog).findByRole('alert')).toHaveTextContent('at least one active admin')
  })
})
