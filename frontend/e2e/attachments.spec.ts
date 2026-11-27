import { test, expect, type Page } from '@playwright/test'
import { signIn } from './helpers.ts'

// Milestone 37: photos, office files and the customer's signature on a job.

// a real 1x1 PNG; the server checks the bytes, not the name
const PNG = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==', 'base64')
const PDF = Buffer.from('%PDF-1.4\n1 0 obj<<>>endobj\ntrailer<<>>\n%%EOF\n', 'ascii')

async function sign(page: Page) {
  const pad = page.getByRole('img', { name: /Signature pad/ })
  const box = (await pad.boundingBox())!
  await page.mouse.move(box.x + 30, box.y + box.height / 2)
  await page.mouse.down()
  for (let i = 1; i <= 10; i++) await page.mouse.move(box.x + 30 + i * 20, box.y + box.height / 2 + (i % 2 ? -15 : 15))
  await page.mouse.up()
}

test('technician adds a photo and the customer signature; the customer sees both but not the office file', async ({ browser }) => {
  const tara = await browser.newPage()
  await signIn(tara, 'tara')
  await tara.goto('/app/technician/jobs')
  await tara.getByRole('tab', { name: 'Done' }).click()
  await tara.getByRole('link', { name: /Lobby AC not cooling/ }).click()
  await tara.getByTestId('photo-input').setInputFiles({ name: 'before.png', mimeType: 'image/png', buffer: PNG })
  await expect(tara.getByText('Photo added')).toBeVisible()
  await expect(tara.getByRole('button', { name: /Open photo before/ })).toBeVisible()

  await tara.getByRole('button', { name: 'Take signature' }).click()
  await sign(tara)
  await tara.getByLabel('Name of the person signing').fill('Meera Rao')
  await tara.getByRole('button', { name: 'Save signature' }).click()
  await expect(tara.getByText('Signed by Meera Rao')).toBeVisible()
  const jobUrl = tara.url()
  await tara.close()

  const ravi = await browser.newPage()
  await signIn(ravi, 'ravi')
  await ravi.goto(`/app/work-orders/${jobUrl.split('/').pop()}`)
  await ravi.getByTestId('file-input').setInputFiles({ name: 'service-report.pdf', mimeType: 'application/pdf', buffer: PDF })
  await expect(ravi.getByText('service-report.pdf')).toBeVisible()
  await expect(ravi.getByText('Signed by Meera Rao')).toBeVisible()
  await ravi.close()

  const meera = await browser.newPage()
  await signIn(meera, 'meera')
  await meera.goto('/app/portal/work-orders')
  await meera.getByRole('link', { name: /Lobby AC not cooling/ }).click()
  await expect(meera.getByRole('heading', { name: 'Photos and signature' })).toBeVisible()
  await expect(meera.getByText('Signed by Meera Rao')).toBeVisible()
  await expect(meera.getByRole('button', { name: /Open photo before/ })).toBeVisible()
  await expect(meera.getByText('service-report.pdf')).toHaveCount(0)
  await meera.close()
})
