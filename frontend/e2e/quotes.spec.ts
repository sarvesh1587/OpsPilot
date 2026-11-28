import { test, expect } from '@playwright/test'
import { signIn } from './helpers.ts'

// Milestone 38: a quote the customer approves in the portal, and an AMC contract that makes its own visit jobs.

test('office sends a quote, the customer approves it, and it becomes a job', async ({ browser }) => {
  const ravi = await browser.newPage()
  await signIn(ravi, 'ravi')
  await ravi.goto('/app/quotes/new')
  await ravi.getByLabel('Find customer').fill('Lakeview')
  await ravi.getByRole('button', { name: 'Hotel Lakeview' }).click()
  await ravi.getByLabel('Title').fill('Second lobby AC unit')
  await ravi.getByLabel('Description').fill('Split AC 1.5 ton, supplied and fitted')
  await ravi.getByLabel('Unit price').fill('42000')
  await ravi.getByRole('button', { name: 'Create draft' }).click()
  await expect(ravi.getByText('Draft quote created')).toBeVisible()
  await ravi.getByRole('button', { name: 'Send to customer' }).click()
  await expect(ravi.getByText('Waiting for the customer.', { exact: false })).toBeVisible()
  await expect(ravi.getByText('₹49,560.00')).toBeVisible() // 42,000 + 18 % tax, worked out by the server
  const quoteUrl = ravi.url()

  const meera = await browser.newPage()
  await signIn(meera, 'meera')
  await meera.goto('/app/portal/quotes')
  await meera.getByRole('link', { name: /Second lobby AC unit/ }).click()
  await meera.getByRole('button', { name: /Approve/ }).click()
  await expect(meera.getByText(/You approved this/)).toBeVisible()
  await meera.close()

  await ravi.goto(quoteUrl)
  await expect(ravi.getByText(/Approved by Meera Rao/)).toBeVisible()
  await ravi.getByRole('button', { name: 'Create job' }).click()
  await ravi.getByRole('dialog').getByLabel('Tara Singh').check()
  await ravi.getByRole('dialog').getByRole('button', { name: 'Create job' }).click()
  await expect(ravi.getByRole('heading', { name: 'Second lobby AC unit' })).toBeVisible()
  await expect(ravi).toHaveURL(/\/app\/work-orders\//)
  await ravi.close()
})

test('an AMC contract creates its visit job, and the customer sees the contract', async ({ browser }) => {
  const ravi = await browser.newPage()
  await signIn(ravi, 'ravi')
  await ravi.goto('/app/contracts')
  await expect(ravi.getByRole('link', { name: /Quarterly AC maintenance/ })).toBeVisible() // from the demo data
  await ravi.getByRole('link', { name: /Quarterly AC maintenance/ }).click()
  await expect(ravi.getByText('No visit yet.', { exact: false })).toBeVisible()
  await ravi.getByRole('button', { name: 'Create next visit now' }).click()
  await expect(ravi.getByRole('link', { name: /Visit 1 · due/ })).toBeVisible()
  await ravi.getByRole('link', { name: /Visit 1 · due/ }).click()
  await expect(ravi.getByRole('heading', { name: 'AMC visit 1: Quarterly AC maintenance' })).toBeVisible()
  await ravi.close()

  const meera = await browser.newPage()
  await signIn(meera, 'meera')
  await meera.goto('/app/portal/contracts')
  await meera.getByRole('link', { name: /Quarterly AC maintenance/ }).click()
  await expect(meera.getByText('Every 3 months (quarterly)')).toBeVisible()
  await expect(meera.getByRole('link', { name: /Visit 1 · due/ })).toBeVisible()
  await meera.close()
})
