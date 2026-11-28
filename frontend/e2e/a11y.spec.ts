import AxeBuilder from '@axe-core/playwright'
import { test, expect, devices, type Page } from '@playwright/test'
import { signIn } from './helpers.ts'

// Automatic WCAG 2.2 A/AA checks (axe-core) on the main screens of every role, in light and dark mode.
// axe finds roughly a third of accessibility problems (contrast, names, roles, structure); keyboard and screen reader
// checks stay manual (see docs/learning/milestone-32.md).

async function expectNoViolations(page: Page, where: string) {
  await page.waitForLoadState('networkidle')
  const { violations } = await new AxeBuilder({ page }).withTags(['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa']).analyze()
  const summary = violations.map((v) => `${v.id} (${v.impact}): ${v.help} -> ${v.nodes.slice(0, 3).map((n) => n.target.join(' ')).join(' | ')}`)
  expect(summary, `accessibility problems on ${where}`).toEqual([])
}

const officePages = ['/app', '/app/service-requests', '/app/work-orders', '/app/schedule', '/app/map', '/app/customers', '/app/assets',
  '/app/inventory/stock', '/app/inventory/movements', '/app/inventory/reorder', '/app/inventory/purchase-orders', '/app/inventory/suppliers', '/app/quotes', '/app/quotes/new', '/app/contracts', '/app/invoices', '/app/reports', '/app/employees', '/app/settings/organization', '/app/notifications']

for (const scheme of ['light', 'dark'] as const) {
  test.describe(`${scheme} mode`, () => {
    test.use({ colorScheme: scheme })

    test('login page', async ({ page }) => {
      await page.goto('/login')
      await expectNoViolations(page, 'login')
    })

    test('public homepage', async ({ page }) => {
      await page.emulateMedia({ reducedMotion: 'reduce' }) // every section shown at once, so axe checks the whole page
      await page.goto('/')
      await expectNoViolations(page, 'homepage')
    })

    test('sign-up and password pages', async ({ page }) => {
      for (const path of ['/signup?code=fresh-co', '/forgot-password', '/reset-password#token=x']) {
        await page.goto(path)
        await expectNoViolations(page, path)
      }
    })

    test('office screens', async ({ page }) => {
      test.slow() // about 20 pages, each checked by axe
      await signIn(page, 'priya')
      for (const path of officePages) {
        await page.goto(path)
        await expectNoViolations(page, path)
      }
      // a detail page and an open dialog
      await page.goto('/app/work-orders')
      await page.getByLabel('Status').selectOption('COMPLETED')
      await page.getByRole('link', { name: /Lobby AC not cooling/ }).click()
      await expectNoViolations(page, 'work order detail')
      await page.goto('/app/work-orders?new=1')
      await expect(page.getByRole('dialog')).toBeVisible()
      await expectNoViolations(page, 'new job dialog')
      await page.keyboard.press('Escape')
      await page.keyboard.press('Control+k')
      await expectNoViolations(page, 'search palette')
    })
  })
}

test.describe('phone', () => {
  const { defaultBrowserType: _w, ...iPhone } = devices['iPhone 13']
  test.use(iPhone)

  test('technician screens', async ({ page }) => {
    await signIn(page, 'tara')
    for (const path of ['/app', '/app/technician/jobs', '/app/technician/route', '/app/technician/schedule']) {
      await page.goto(path)
      await expectNoViolations(page, path)
    }
  })

  test('customer screens', async ({ page }) => {
    await signIn(page, 'meera')
    for (const path of ['/app', '/app/portal/requests', '/app/portal/requests/new', '/app/portal/work-orders', '/app/portal/invoices', '/app/portal/equipment', '/app/portal/quotes', '/app/portal/contracts']) {
      await page.goto(path)
      await expectNoViolations(page, path)
    }
  })
})

test('keyboard only: skip link, search palette, dialog', async ({ page }) => {
  await signIn(page, 'ravi')
  await page.keyboard.press('Tab')
  await expect(page.getByRole('link', { name: 'Skip to main content' })).toBeFocused()
  await page.keyboard.press('Enter')
  await expect(page.locator('#main')).toBeFocused()

  await page.keyboard.press('Control+k')
  await expect(page.getByRole('combobox')).toBeFocused()
  await page.keyboard.type('Sched')
  await page.keyboard.press('Enter')
  await expect(page).toHaveURL(/\/app\/schedule$/)

  await page.goto('/app/work-orders?new=1')
  await expect(page.getByRole('dialog')).toBeVisible()
  await page.keyboard.press('Escape')
  await expect(page.getByRole('dialog')).toBeHidden()
})
