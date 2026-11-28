import { test, expect } from '@playwright/test'
import { signIn, org } from './helpers.ts'

// The public side: homepage -> sign-up, forgot password, change password (Milestone 35).

test('a company goes from the homepage to its own new organization', async ({ page }) => {
  const code = `e2e-${Date.now().toString(36)}`
  await page.goto('/')
  await page.getByLabel('Choose your organization code').fill(code)
  await page.getByRole('button', { name: /Create your workspace/ }).click()

  await expect(page).toHaveURL(new RegExp(`/signup\\?code=${code}`))
  await expect(page.getByLabel('Organization code')).toHaveValue(code)
  await expect(page.getByText('Available')).toBeVisible()
  await page.getByLabel('Company name').fill('E2E Breeze Services')
  await page.getByLabel('Your name').fill('Dev Admin')
  await page.getByLabel('Your work email').fill(`dev@${code}.example`)
  await page.getByRole('button', { name: 'Create workspace' }).click()
  await expect(page.getByRole('heading', { name: 'Check your email' })).toBeVisible()

  // the same code is now taken
  await page.goto(`/signup?code=${code}`)
  await expect(page.getByText(/Taken/)).toBeVisible()
})

test('forgot password answers the same for an unknown address', async ({ page }) => {
  await page.goto('/login')
  await page.getByRole('link', { name: 'Forgot password?' }).click()
  // wait for the new page: the login page has an "Organization code" field too, and filling that one was a race
  await expect(page.getByRole('heading', { name: 'Reset your password' })).toBeVisible()
  await page.getByLabel('Organization code').fill(org())
  await page.getByLabel('Email').fill('nobody-here@example.com')
  await page.getByRole('button', { name: 'Send reset link' }).click()
  await expect(page.getByText(/a reset link is on its way/)).toBeVisible()
})

test('a wrong current password is refused when changing it', async ({ page }) => {
  await signIn(page, 'ravi')
  await page.getByRole('button', { name: 'Change password' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel('Current password').fill('definitely-not-it')
  await dialog.getByLabel('New password', { exact: true }).fill('a-long-new-passphrase')
  await dialog.getByLabel('Repeat new password').fill('a-long-new-passphrase')
  await dialog.getByRole('button', { name: 'Change password' }).click()
  await expect(dialog.getByText('This is not your current password')).toBeVisible()
})
