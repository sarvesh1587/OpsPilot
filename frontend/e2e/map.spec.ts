import { test, expect, devices } from '@playwright/test'
import { nav, signIn } from './helpers.ts'

// D-081: site pins, live technician location, office map, technician day route. Map tiles are blocked in tests;
// markers and lists are still real.

test.describe('on a phone', () => {
  const { defaultBrowserType: _w, ...iPhone } = devices['iPhone 13']
  // Tara's phone "is" in central Pune
  test.use({ ...iPhone, geolocation: { latitude: 18.5204, longitude: 73.8567, accuracy: 20 }, permissions: ['geolocation'] })

  test("a technician sees today's route and shares her location", async ({ page }) => {
    await signIn(page, 'tara')
    await nav(page, 'Route')
    await expect(page.getByRole('heading', { name: "Today's route" })).toBeVisible()
    const first = page.getByRole('listitem').filter({ hasText: 'Hotel Lakeview' }).first()
    await expect(first.getByRole('link', { name: 'Directions' })).toHaveAttribute('href', /destination=18\.5196%2C73\.8553/)
    await expect(page.getByRole('region', { name: "Map of today's visits" }).locator('[title*="Hotel Lakeview"]')).toHaveCount(1)

    await page.getByRole('button', { name: 'Share my location' }).click()
    await expect(page.getByText('Sharing your location with the office')).toBeVisible()
  })
})

test('the office sees the job and the technician on the map, and pins a site', async ({ page }) => {
  await signIn(page, 'ravi')
  await nav(page, 'Map')
  const map = page.getByRole('region', { name: "Map of the day's jobs and technicians" })
  await expect(map.locator('[title*="Hotel Lakeview"]')).toHaveCount(1)
  await expect(map.locator('[title^="Tara Singh"]')).toHaveCount(1) // shared by the phone test above
  await expect(page.getByRole('heading', { name: 'Technicians on the map (1)' })).toBeVisible()

  // pin the cafe, which isn't on the map yet
  await page.goto('/app/customers')
  await page.getByRole('link', { name: 'Green Leaf Cafe' }).click()
  await expect(page.getByText(/Not pinned yet/)).toBeVisible()
  await page.getByLabel('Latitude, longitude').fill('18.5236, 73.8412')
  await page.getByRole('button', { name: 'Show on map' }).click()
  await page.getByRole('button', { name: 'Save pin' }).click()
  await expect(page.getByText('Pinned at 18.5236, 73.8412.', { exact: false })).toBeVisible()
})
