import { test, expect, devices } from '@playwright/test'
import { signIn } from './helpers.ts'

// D-080: the language is saved on the account, so it follows the user to another phone or browser.
const { defaultBrowserType: _w, ...iPhone } = devices['iPhone 13']
test.use(iPhone)

test('a technician switches to Hindi, and it comes back on a fresh browser after signing in', async ({ page, browser }) => {
  await signIn(page, 'tara')
  await page.getByRole('button', { name: /Switch to Hindi/ }).click()
  await expect(page.getByRole('heading', { name: /नमस्ते/ })).toBeVisible()
  await expect(page.getByRole('navigation', { name: 'Main' }).getByRole('link', { name: 'जॉब' })).toBeVisible()
  await expect(page.locator('html')).toHaveAttribute('lang', 'hi')

  // a brand-new browser, nothing saved on the device: the login page is English, the account brings Hindi back
  const other = await browser.newContext({ ...iPhone })
  const phone = await other.newPage()
  await signIn(phone, 'tara')
  await expect(phone.getByRole('heading', { name: /नमस्ते/ })).toBeVisible()
  await expect(phone.getByRole('link', { name: 'आज का रूट' })).toBeVisible()
  await other.close()

  // back to English so the other stories read as before
  await page.getByRole('button', { name: /Switch to English/ }).click()
  await expect(page.getByRole('heading', { name: /Hello/ })).toBeVisible()
})

// whatever happens above, Tara ends in English again, so the later stories read as written
test.afterEach(async ({ page }) => {
  const toEnglish = page.getByRole('button', { name: /Switch to English/ })
  if (await toEnglish.isVisible().catch(() => false)) await toEnglish.click()
})
