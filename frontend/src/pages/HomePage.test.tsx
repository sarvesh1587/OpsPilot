import { render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { HomePage } from '@/pages/HomePage'

describe('HomePage', () => {
  afterEach(() => vi.unstubAllGlobals())

  it('offers log in and sign up to visitors, and sends the chosen code to sign-up', async () => {
    const assign = vi.fn()
    vi.stubGlobal('location', { ...window.location, assign })
    render(<HomePage />)
    expect(screen.getByRole('heading', { level: 1 })).toBeInTheDocument()
    expect(screen.getAllByRole('link', { name: 'Log in' })[0]).toHaveAttribute('href', '/login')
    expect(screen.queryByRole('link', { name: 'Open OpsPilot' })).toBeNull()

    await userEvent.type(screen.getByLabelText('Choose your organization code'), ' Cool-Air ')
    await userEvent.click(screen.getByRole('button', { name: /create your workspace/i }))
    expect(assign).toHaveBeenCalledWith('/signup?code=cool-air')
  })

  it('shows a signed-in user the way into the app instead of log in', () => {
    render(<HomePage appHome="/app" />)
    expect(screen.getAllByRole('link', { name: 'Open OpsPilot' })[0]).toHaveAttribute('href', '/app')
    expect(screen.queryByRole('link', { name: 'Log in' })).toBeNull()
    expect(screen.queryByLabelText('Choose your organization code')).toBeNull()
  })
})
