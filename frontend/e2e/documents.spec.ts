import { test, expect } from '@playwright/test'
import { signIn } from './helpers.ts'

// Milestone 36: organization details on a printable invoice, and CSV exports.

test('admin fills in the GSTIN and it appears on the printed invoice', async ({ page }) => {
  await signIn(page, 'priya')
  await page.goto('/app/settings/organization')
  await page.getByLabel('GSTIN / tax number').fill('27abcde1234f1z5')
  await page.getByLabel('Invoice footer (bank details, payment terms)').fill('Bank: Demo Bank, A/c 0001 (test data)')
  await page.getByRole('button', { name: 'Save details' }).click()
  await expect(page.getByText('Organization details saved')).toBeVisible()

  await page.goto('/app/invoices')
  await page.getByRole('link', { name: /INV-000001/ }).first().click()
  await page.getByRole('link', { name: 'Print / PDF' }).click()
  await expect(page.getByText('Tax invoice')).toBeVisible()
  await expect(page.getByText('27ABCDE1234F1Z5')).toBeVisible()
  await expect(page.getByText('Bank: Demo Bank, A/c 0001 (test data)')).toBeVisible()
  await expect(page.getByRole('button', { name: 'Print or save as PDF' })).toBeVisible()
})

test('office exports customers as a CSV file', async ({ page }) => {
  await signIn(page, 'ravi')
  await page.goto('/app/customers')
  const download = page.waitForEvent('download')
  await page.getByRole('button', { name: 'Export CSV' }).click()
  const file = await download
  expect(file.suggestedFilename()).toMatch(/-customers-\d{4}-\d{2}-\d{2}\.csv$/)
  const text = await (await file.createReadStream()).toArray().then((chunks) => Buffer.concat(chunks).toString('utf8'))
  expect(text.split('\r\n')[0]).toContain('Name,Type,Status')
  expect(text).toContain('Hotel Lakeview')
})
