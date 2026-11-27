import { test, expect, devices } from '@playwright/test'
import { signIn, nav, tomorrow, env, org, email } from './helpers.ts'

// One story across every role, on the organization global-setup just registered.

test('manager turns the waiting request into a scheduled job for Tara', async ({ page }) => {
  await signIn(page, 'ravi')
  await nav(page, 'Service requests')
  await page.getByRole('link', { name: /Ice machine not making ice/ }).click()
  await page.getByRole('button', { name: 'Approve' }).click()
  await page.getByRole('dialog').getByRole('button', { name: 'Approve' }).click()

  await page.getByRole('button', { name: 'Create work order' }).click()
  const dialog = page.getByRole('dialog')
  await dialog.getByLabel(/Tara Singh/).check()
  await dialog.getByRole('button', { name: /Create work order/ }).click()

  await page.getByRole('button', { name: 'Schedule', exact: true }).click()
  await dialog.getByLabel('Start').fill(`${tomorrow()}T10:00`)
  await dialog.getByLabel('End').fill(`${tomorrow()}T11:00`)
  await dialog.getByRole('button', { name: 'Save visit time' }).click()
  await expect(page.getByText(/10:00 AM/)).toBeVisible() // shown in the organization's time zone

  await nav(page, 'Schedule')
  await expect(page.getByRole('rowheader', { name: 'Tara Singh' })).toBeVisible()
})

test.describe('on a phone', () => {
  const { defaultBrowserType: _webkit, ...iPhone } = devices['iPhone 13'] // iPhone size and touch, but run in Chromium
  test.use(iPhone)

  test('technician accepts a new job', async ({ page }) => {
    await signIn(page, 'tara')
    await page.getByRole('link', { name: /new jobs? need/ }).click()
    await page.getByRole('link', { name: /Quarterly chiller maintenance/ }).click()
    await page.getByRole('button', { name: 'Accept job' }).click()
    await expect(page.getByRole('button', { name: /start work/ })).toBeVisible()
  })

  test('customer sees what is still to pay and cannot open office pages', async ({ page }) => {
    await signIn(page, 'meera')
    await page.goto('/app/portal/invoices')
    await page.getByRole('link', { name: /INV-000001/ }).click()
    await expect(page.getByText('Still to pay')).toBeVisible()

    await page.goto('/app/work-orders') // office only: the guard sends a customer back to their home
    await expect(page).toHaveURL(/\/app$/)
    await expect(page.getByRole('heading', { name: /Hello/ })).toBeVisible()
  })
})

test('a login from this organization does not work with another organization code', async ({ page }) => {
  await page.goto('/login')
  await page.getByLabel('Organization code').fill('demo-other-org')
  await page.getByLabel('Email').fill(email('ravi'))
  await page.getByLabel('Password').fill(env('OPSPILOT_DEMO_PASSWORD'))
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByText('Organization, email or password is not correct.')).toBeVisible()
})

test('platform admin finds the new organization', async ({ page }) => {
  await page.goto('/login?platform')
  await page.getByLabel('Email').fill(env('OPSPILOT_BOOTSTRAP_SUPER_ADMIN_EMAIL'))
  await page.getByLabel('Password').fill(env('OPSPILOT_BOOTSTRAP_SUPER_ADMIN_PASSWORD'))
  await page.getByRole('button', { name: 'Sign in' }).click()
  await expect(page.getByText(org(), { exact: true }).first()).toBeVisible()
})
